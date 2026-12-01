package com.prog2.catalog.synchronization.infrastructure.persistence.adapter;

import com.prog2.catalog.synchronization.domain.exception.CatalogDiscontinuityException;
import com.prog2.catalog.synchronization.domain.model.CatalogData;
import com.prog2.catalog.synchronization.domain.model.CatalogState;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogSynchronizationRepository;
import com.prog2.catalog.synchronization.infrastructure.persistence.entity.CatalogSyncStateEntity;
import com.prog2.catalog.synchronization.infrastructure.persistence.mapper.CatalogSnapshotPersistenceMapper;
import com.prog2.catalog.synchronization.infrastructure.persistence.repository.JpaCatalogSyncStateRepository;
import com.prog2.catalog.synchronization.infrastructure.persistence.repository.JpaProfessionalCategoryRepository;
import com.prog2.catalog.synchronization.infrastructure.persistence.repository.JpaProfessionalRepository;
import com.prog2.catalog.synchronization.infrastructure.persistence.repository.JpaWeeklyScheduleRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Guarda los datos y su versión en una sola transacción: quedan los dos o ninguno. */
@Component
@RequiredArgsConstructor
public class JpaCatalogSynchronizationAdapter implements CatalogSynchronizationRepository {
    private final JpaProfessionalCategoryRepository categories;
    private final JpaProfessionalRepository professionals;
    private final JpaWeeklyScheduleRepository schedules;
    private final JpaCatalogSyncStateRepository states;
    private final CatalogSnapshotPersistenceMapper mapper;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public CatalogState findState() {
        return mapper.toDomain(state());
    }

    @Override
    @Transactional
    public void replace(CatalogData snapshot) {
        schedules.deleteAllInBatch();
        professionals.deleteAllInBatch();
        categories.deleteAllInBatch();
        save(snapshot);
    }

    @Override
    @Transactional
    public void apply(CatalogData changes) {
        save(changes);
    }

    /** Guarda por ID: inserta lo nuevo y actualiza lo existente. El orden respeta las claves foráneas. */
    private void save(CatalogData data) {
        try {
            categories.saveAllAndFlush(data.categories().stream().map(mapper::toEntity).toList());
            professionals.saveAllAndFlush(data.professionals().stream().map(mapper::toEntity).toList());
            schedules.saveAllAndFlush(data.schedules().stream().map(mapper::toEntity).toList());
            state().setAppliedVersion(data.version());
        } catch (DataIntegrityViolationException _) {
            throw new CatalogDiscontinuityException("INVALID_REFERENCES");
        }
    }

    @Override
    @Transactional
    public void markChecked(long publishedVersion) {
        var state = state();
        state.setObservedVersion(publishedVersion);
        state.setLastCheckedAt(clock.instant());
        state.setLastError(null);
    }

    @Override
    @Transactional
    public void markFailed(String error) {
        state().setLastError(error);
    }

    private CatalogSyncStateEntity state() {
        return states.findById(CatalogSyncStateEntity.SINGLE_ROW).orElseThrow();
    }
}
