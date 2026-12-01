package com.prog2.catalog.synchronization.domain.ports.out;

import com.prog2.catalog.synchronization.domain.model.CatalogData;
import com.prog2.catalog.synchronization.domain.model.CatalogVersions;

/**
 * Versiones e historial publicados en Redis. Sus operaciones lanzan CatalogDiscontinuityException si los
 * datos faltan o no son válidos, y SynchronizationException si Redis no responde.
 */
public interface CatalogChangesGateway {
    CatalogVersions findVersions();

    /** @return estado vigente de las entidades que cambiaron en esa versión */
    CatalogData findChanges(long version);
}
