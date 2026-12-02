package com.prog2.catalog.synchronization.infrastructure.config;

import com.prog2.catalog.synchronization.infrastructure.messaging.CatalogUpdatedListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.util.backoff.FixedBackOff;

/** Comportamiento de Kafka y de la tarea periódica de la sincronización. */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
public class SynchronizationConfiguration {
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
