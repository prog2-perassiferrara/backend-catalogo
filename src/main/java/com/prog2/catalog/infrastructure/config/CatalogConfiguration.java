package com.prog2.catalog.infrastructure.config;

import com.prog2.catalog.infrastructure.client.HttpTransport;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.web.reactive.function.client.WebClient;

/** Objetos de librerías y configuración compartida. Las clases propias se descubren con @Component. */
@Configuration(proxyBeanMethods = false)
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
}
