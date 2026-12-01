package com.prog2.catalog.synchronization.domain.ports.out;

import com.prog2.catalog.synchronization.domain.model.CatalogData;

/** Descarga de la copia completa por REST. */
public interface CatalogSnapshotGateway {
    /** @throws com.prog2.catalog.synchronization.domain.exception.SynchronizationException si no se obtiene una copia válida */
    CatalogData fetch(String token);
}
