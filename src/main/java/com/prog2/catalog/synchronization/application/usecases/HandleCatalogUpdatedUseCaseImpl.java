package com.prog2.catalog.synchronization.application.usecases;

import com.prog2.catalog.synchronization.domain.ports.in.HandleCatalogUpdatedUseCase;
import com.prog2.catalog.synchronization.domain.ports.in.SynchronizeCatalogUseCase;
import com.prog2.catalog.synchronization.domain.ports.out.ProcessedEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * El aviso solo indica que hay algo nuevo: los datos se leen de Redis o del snapshot. El eventId se guarda
 * después de sincronizar. Si el servicio cae en el medio, Kafka lo entrega otra vez y sincronizar no repite nada.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HandleCatalogUpdatedUseCaseImpl implements HandleCatalogUpdatedUseCase {
    private final ProcessedEventRepository events;
    private final SynchronizeCatalogUseCase synchronization;

    @Override
    public void handle(String eventId, long newVersion) {
        if (events.exists(eventId)) {
            log.info("Event {} was already processed", eventId);
            return;
        }
        synchronization.synchronize();
        events.add(eventId, newVersion);
    }
}
