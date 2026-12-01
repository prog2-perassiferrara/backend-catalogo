package com.prog2.catalog.infrastructure.config;

import com.prog2.catalog.infrastructure.client.HttpTransport;
import com.prog2.catalog.synchronization.infrastructure.messaging.CatalogUpdatedListener;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.util.backoff.FixedBackOff;
import org.springframework.web.reactive.function.client.WebClient;

/** Objetos de librerías y configuración compartida. Las clases propias se descubren con @Component. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class CatalogConfiguration {
    @Bean
    IntegrationProperties integrationProperties(Environment environment) {
        return IntegrationProperties.from(environment);
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    WebClient centralClient(IntegrationProperties properties,
            @Value("${app.central.http-timeout}") Duration timeout) {
        return HttpTransport.client(properties.baseUrl(), timeout);
    }

    /**
     * Si un aviso no se puede procesar, se reintenta tres veces y después se detiene el listener sin
     * confirmar el offset. La tarea periódica lo inicia otra vez y Kafka repite la entrega.
     */
    @Bean
    DefaultErrorHandler catalogKafkaErrorHandler(KafkaListenerEndpointRegistry listeners) {
        var handler = new DefaultErrorHandler((_, _) ->
                listeners.getListenerContainer(CatalogUpdatedListener.ID).stop(() -> {}),
                new FixedBackOff(1000, 3));
        handler.setAckAfterHandle(false);
        handler.setCommitRecovered(false);
        return handler;
    }
}
