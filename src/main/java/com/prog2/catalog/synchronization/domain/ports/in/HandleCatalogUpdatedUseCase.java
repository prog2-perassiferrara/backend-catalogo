package com.prog2.catalog.synchronization.domain.ports.in;

/** Procesa el aviso de una nueva versión. Si retorna, la sincronización quedó guardada. */
public interface HandleCatalogUpdatedUseCase {
    void handle(String eventId, long newVersion);
}
