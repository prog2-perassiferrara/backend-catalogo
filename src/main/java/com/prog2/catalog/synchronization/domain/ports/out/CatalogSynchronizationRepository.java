package com.prog2.catalog.synchronization.domain.ports.out;

import com.prog2.catalog.synchronization.domain.model.CatalogData;
import com.prog2.catalog.synchronization.domain.model.CatalogState;

/** Escritura de la copia local. Los datos y su versión se guardan en la misma transacción. */
public interface CatalogSynchronizationRepository {
    CatalogState findState();

    /** Reemplaza toda la copia por el snapshot. */
    void replace(CatalogData snapshot);

    /**
     * Guarda los cambios de una versión. Repetirla no altera el resultado.
     *
     * @throws com.prog2.catalog.synchronization.domain.exception.CatalogDiscontinuityException si los
     *     datos hacen referencia a filas que no existen
     */
    void apply(CatalogData changes);

    /** Registra que la versión publicada se comprobó correctamente. */
    void markChecked(long publishedVersion);

    void markFailed(String error);
}
