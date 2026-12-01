package com.prog2.catalog.synchronization.domain.ports.in;

/** Pone al día la copia local con la versión publicada. */
public interface SynchronizeCatalogUseCase {
    /**
     * Usa incrementos si puede continuar desde la versión local, o un snapshot en otro caso.
     *
     * @throws com.prog2.catalog.synchronization.domain.exception.SynchronizationException si no pudo
     *     terminar. La copia anterior se conserva y el error queda informado en el estado
     */
    void synchronize();
}
