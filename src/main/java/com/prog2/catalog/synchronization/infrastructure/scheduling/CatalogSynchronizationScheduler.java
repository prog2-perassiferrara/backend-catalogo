package com.prog2.catalog.synchronization.infrastructure.scheduling;

import com.prog2.catalog.synchronization.domain.exception.SynchronizationException;
import com.prog2.catalog.synchronization.domain.ports.in.GetCatalogStatusUseCase;
import com.prog2.catalog.synchronization.domain.ports.in.SynchronizeCatalogUseCase;
import com.prog2.catalog.synchronization.infrastructure.messaging.CatalogUpdatedListener;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Sincroniza al arrancar y después cada 30 s, así se recupera también un aviso de Kafka perdido. */
@Slf4j
@Component
@RequiredArgsConstructor
public class CatalogSynchronizationScheduler {
    private final SynchronizeCatalogUseCase synchronization;
    private final GetCatalogStatusUseCase status;
    private final KafkaListenerEndpointRegistry listeners;

    @Scheduled(fixedDelayString = "${app.synchronization.interval}")
    public void run() {
        try {
            synchronization.synchronize();
            var current = status.get();
            log.info("Catalog checked: {}, version {}", current.state(), current.appliedVersion());
        } catch (SynchronizationException failure) {
            log.warn("Catalog not synchronized: {}", failure.getMessage());
        } finally {
            restartListener();
        }
    }

    /** El listener se detiene si no pudo procesar un aviso. Al volver, Kafka lo entrega otra vez. */
    private void restartListener() {
        var listener = listeners.getListenerContainer(CatalogUpdatedListener.ID);
        if (listener != null && !listener.isRunning()) listener.start();
    }
}
