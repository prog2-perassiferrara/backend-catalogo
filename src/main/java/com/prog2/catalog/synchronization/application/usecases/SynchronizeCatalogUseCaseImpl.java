package com.prog2.catalog.synchronization.application.usecases;

import com.prog2.catalog.synchronization.domain.exception.CatalogDiscontinuityException;
import com.prog2.catalog.synchronization.domain.exception.SynchronizationException;
import com.prog2.catalog.synchronization.domain.model.CatalogState;
import com.prog2.catalog.synchronization.domain.model.CatalogVersions;
import com.prog2.catalog.synchronization.domain.ports.in.SynchronizeCatalogUseCase;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogChangesGateway;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogSnapshotGateway;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogSynchronizationRepository;
import com.prog2.catalog.synchronization.domain.ports.out.TechnicalAccessGateway;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Decide entre incrementos y snapshot. Es synchronized porque la tarea periódica y el listener de Kafka
 * pueden pedirla a la vez, y la versión local se lee y se avanza de a una sincronización.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SynchronizeCatalogUseCaseImpl implements SynchronizeCatalogUseCase {
    private final CatalogSynchronizationRepository repository;
    private final CatalogChangesGateway changes;
    private final CatalogSnapshotGateway snapshots;
    private final TechnicalAccessGateway access;

    @Override
    public synchronized void synchronize() {
        try {
            var state = repository.findState();
            if (state.hasCopy()) update(state);
            else rebuild("NO_COPY", 0);
        } catch (SynchronizationException failure) {
            repository.markFailed(failure.getMessage());
            throw failure;
        }
    }

    private void update(CatalogState state) {
        long published = 0;
        try {
            var versions = changes.findVersions();
            published = versions.current();
            applyIncrements(state, versions);
        } catch (CatalogDiscontinuityException discontinuity) {
            rebuild(discontinuity.getMessage(), published);
        }
    }

    /** Aplica en orden las versiones que faltan. Si se corta, la próxima vez sigue desde la última guardada. */
    private void applyIncrements(CatalogState state, CatalogVersions published) {
        if (!published.canContinueFrom(state.appliedVersion())) {
            throw new CatalogDiscontinuityException("HISTORY_UNAVAILABLE");
        }
        for (long version = state.appliedVersion() + 1; version <= published.current(); version++) {
            repository.apply(changes.findChanges(version));
            log.info("Catalog version {} applied", version);
        }
        repository.markChecked(published.current());
    }

    /**
     * Reemplaza la copia. Si el snapshot es anterior a lo publicado en Redis, la copia no queda vigente.
     *
     * @param published versión publicada en Redis, o 0 si no se conoce
     */
    private void rebuild(String reason, long published) {
        log.info("Rebuilding catalog from snapshot: {}", reason);
        var snapshot = snapshots.fetch(access.getToken());
        repository.replace(snapshot);
        repository.markChecked(Math.max(snapshot.version(), published));
        log.info("Catalog snapshot {} applied", snapshot.version());
    }
}
