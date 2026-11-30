package com.prog2.catalog.infrastructure.config;

import lombok.RequiredArgsConstructor;
import org.apache.kafka.clients.consumer.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.listener.*;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.stereotype.Component;
import com.prog2.catalog.synchronization.infrastructure.messaging.CatalogUpdatedListener;

/** Arranque y detención del consumidor administrado por Spring. */
@Component
@RequiredArgsConstructor
public class CatalogRemoteClients {
    private static final Logger LOGGER = LoggerFactory.getLogger(CatalogRemoteClients.class);
    private final KafkaListenerEndpointRegistry registry;
    private boolean stopped;

    /** Arranca el consumo una vez disponible una copia confirmada. */
    public synchronized void start() {
        if (stopped) return;
        var consumer = registry.getListenerContainer(CatalogUpdatedListener.ID);
        if (!consumer.isRunning()) {
            try { consumer.start(); }
            catch (RuntimeException failure) {
                consumer.stop(() -> { });
                throw failure;
            }
        }
    }

    /** Detención asíncrona válida también cuando la solicita el propio hilo consumidor. */
    public synchronized void stopConsumer() {
        stopped = true;
        var consumer = registry.getListenerContainer(CatalogUpdatedListener.ID);
        if (consumer != null) { consumer.stop(() -> { }); }
    }

    public CommonErrorHandler errorHandler() {
        return new CommonErrorHandler() {
            @Override public boolean isAckAfterHandle() { return false; }
            @Override public boolean handleOne(Exception error, ConsumerRecord<?, ?> message,
                    Consumer<?, ?> source, MessageListenerContainer owner) {
                LOGGER.error("CATALOG_LISTENER_UNEXPECTED_FAILURE");
                stopConsumer();
                return false;
            }
            @Override public void handleOtherException(Exception error, Consumer<?, ?> source,
                    MessageListenerContainer owner, boolean batch) {
                // Frontera del cliente: autenticación/autorización no son cortes temporales de transporte.
                if (error instanceof org.apache.kafka.common.errors.AuthenticationException
                        || error instanceof org.apache.kafka.common.errors.AuthorizationException) {
                    LOGGER.error("CATALOG_KAFKA_ACCESS_REJECTED");
                    stopConsumer();
                } else {
                    LOGGER.warn("CATALOG_KAFKA_TEMPORARILY_UNAVAILABLE");
                }
            }
        };
    }

}
