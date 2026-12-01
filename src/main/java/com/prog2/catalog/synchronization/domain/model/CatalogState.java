package com.prog2.catalog.synchronization.domain.model;

import com.prog2.catalog.synchronization.domain.enums.CatalogAvailability;
import java.time.Duration;
import java.time.Instant;

/**
 * Estado guardado de la copia local.
 *
 * @param appliedVersion versión de los datos guardados, o null si no hay copia
 * @param observedVersion versión publicada según la última comprobación
 * @param lastError código del último fallo, o null si el último intento terminó bien
 */
public record CatalogState(Long appliedVersion, Long observedVersion, Instant lastCheckedAt, String lastError) {
    private static final Duration MAX_AGE = Duration.ofSeconds(60);

    /** @return si hay una copia confirmada, aunque esté vacía o atrasada */
    public boolean hasCopy() {
        return appliedVersion != null;
    }

    public CatalogStatus status(Instant now) {
        return new CatalogStatus(
                availability(now), hasCopy(), appliedVersion, observedVersion, lastCheckedAt, now);
    }

    private CatalogAvailability availability(Instant now) {
        if (!hasCopy()) return CatalogAvailability.NO_COPY;
        if (lastError != null) return CatalogAvailability.FAILED;
        boolean recent = lastCheckedAt != null && !lastCheckedAt.isAfter(now)
                && !lastCheckedAt.plus(MAX_AGE).isBefore(now);
        return recent && appliedVersion.equals(observedVersion)
                ? CatalogAvailability.CURRENT : CatalogAvailability.STALE;
    }
}
