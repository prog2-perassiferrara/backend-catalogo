package com.prog2.catalog.synchronization.infrastructure.persistence.adapter;

import com.prog2.catalog.synchronization.domain.enums.*;
import com.prog2.catalog.synchronization.domain.enums.SynchronizationPhase;
import com.prog2.catalog.synchronization.domain.exception.*;
import com.prog2.catalog.synchronization.domain.model.*;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogSnapshotRepository;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogUpdateRepository;
import com.prog2.catalog.synchronization.infrastructure.persistence.entity.*;
import com.prog2.catalog.synchronization.infrastructure.persistence.mapper.CatalogSnapshotPersistenceMapper;
import com.prog2.catalog.synchronization.infrastructure.persistence.mapper.CatalogStorageFailureMapper;
import com.prog2.catalog.synchronization.infrastructure.persistence.repository.*;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Aplica datos y metadata de catálogo. El resultado solo sale después del commit. */
@Component
@RequiredArgsConstructor
public final class JpaCatalogSynchronizationAdapter implements CatalogUpdateRepository, CatalogSnapshotRepository {
    private final JpaProfessionalCategoryRepository categories;
    private final JpaProfessionalRepository professionals;
    private final JpaWeeklyScheduleRepository schedules;
    private final JpaCatalogSyncStateRepository states;
    private final JpaCatalogProcessedEventRepository events;
    private final JpaCatalogRejectedRecordRepository rejections;
    private final CatalogSnapshotPersistenceMapper mapper;
    private final Clock clock;
    private final EntityManager entityManager;
    private final CatalogTransactions transactions;

    @Override
    public void beginAttempt(UUID runId, Instant now) {
        writeVoid(() -> locked().begin(runId, now));
    }

    @Override
    public CatalogState finishAttempt(UUID runId, SynchronizationPhase phase, String diagnostic) {
        return write(() -> {
            CatalogSyncStateEntity state = locked();
            // Si el commit terminó mientras esperábamos este bloqueo, conservar su éxito confirmado.
            if (!runId.toString().equals(state.getAppliedRunId())
                    && runId.toString().equals(state.getLastRunId())) {
                state.finish(runId, phase, diagnostic);
            }
            return mapper.toDomain(state);
        });
    }

    /**
     * Sustituye tres colecciones y metadata en una transacción nueva. Nunca usar TRUNCATE:
     * su commit implícito rompería la posibilidad de rollback.
     *
     * @param runId identificador que hace idempotente esta aplicación
     * @param snapshot copia completa validada
     * @return metadata confirmada por la transacción
     * @throws CatalogSnapshotException si la versión retrocede
     */
    @Override
    public CatalogState replace(UUID runId, CatalogSnapshot snapshot) {
        return write(() -> {
            snapshot.validate();
            CatalogSyncStateEntity state = locked();
            if (runId.toString().equals(state.getAppliedRunId())) {
                return mapper.toDomain(state);
            }
            if (state.getAppliedVersion() != null && snapshot.snapshotVersion() < state.getAppliedVersion()) {
                throw new CatalogSnapshotException(SnapshotFailureKind.TERMINAL, "SNAPSHOT_VERSION_REGRESSION");
            }
            schedules.deleteAllInBatch();
            professionals.deleteAllInBatch();
            categories.deleteAllInBatch();
            // Los borrados masivos no actualizan el contexto JPA; no reutilizar entidades previas.
            entityManager.clear();
            writeRows(snapshot.professionalCategories(), snapshot.professionals(), snapshot.weeklySchedules(), false);
            state.applied(runId, snapshot.snapshotVersion(), snapshot.generatedAt(), clock.instant());
            return mapper.toDomain(states.saveAndFlush(state));
        });
    }

    @Override
    public CatalogState getState() {
        return read(() -> mapper.toDomain(states.findById(1L).orElseThrow()));
    }

    @Override
    public boolean isProcessed(String eventId) {
        return read(() -> hasProcessedEvent(eventId));
    }

    @Override
    public boolean isRejected(RejectedCatalogRecord rejection) {
        return read(() -> hasRejectedRecord(rejection));
    }

    @Override
    public CatalogState apply(UUID runId, CatalogChangesBatch batch, CatalogNotification notification) {
        return write(() -> {
            CatalogSyncStateEntity state = locked();
            if (runId.toString().equals(state.getAppliedRunId())) {
                return mapper.toDomain(state);
            }
            if (notification != null && hasProcessedEvent(notification.eventId())) {
                return mapper.toDomain(state);
            }
            requireBase(state, batch.baseVersion());
            batch.validate();
            writeRows(batch.categories(), batch.professionals(), batch.schedules(), true);
            state.updated(runId, batch.publication().currentVersion(), clock.instant());
            if (notification != null) {
                receipt(state, notification);
            }
            states.saveAndFlush(state);
            return mapper.toDomain(state);
        });
    }

    @Override
    public void recordCovered(CatalogNotification notification) {
        writeVoid(() -> receipt(locked(), notification));
    }

    @Override
    public void recordRejection(RejectedCatalogRecord rejection) {
        writeVoid(() -> {
            if (!hasRejectedRecord(rejection)) {
                rejections.saveAndFlush(
                        new CatalogRejectedRecordEntity(key(rejection), rejection.safeCode(), clock.instant()));
            }
        });
    }

    @Override
    public CatalogState checked(CatalogPublication publication) {
        return write(() -> {
            CatalogSyncStateEntity state = locked();
            requireBase(state, publication.currentVersion());
            state.checked(publication.currentVersion(), clock.instant());
            return mapper.toDomain(states.saveAndFlush(state));
        });
    }

    @Override
    public CatalogState report(SynchronizationPhase phase, String safeCode) {
        return write(() -> {
            CatalogSyncStateEntity state = locked();
            state.report(phase, safeCode, clock.instant());
            return mapper.toDomain(states.saveAndFlush(state));
        });
    }

    private void writeRows(List<ProfessionalCategory> newCategories, List<Professional> newProfessionals,
            List<WeeklySchedule> newSchedules, boolean incremental) {
        categories.saveAllAndFlush(newCategories.stream().map(mapper::toEntity).toList());
        // Un snapshot valida todas sus referencias. Un lote incremental también apunta a filas existentes.
        if (incremental && newProfessionals.stream().anyMatch(value -> !categories.existsById(value.categoryId()))) {
            throw missingReference();
        }
        professionals.saveAllAndFlush(newProfessionals.stream().map(mapper::toEntity).toList());
        if (incremental && newSchedules.stream().anyMatch(value -> !professionals.existsById(value.professionalId()))) {
            throw missingReference();
        }
        schedules.saveAllAndFlush(newSchedules.stream().map(mapper::toEntity).toList());
    }

    private boolean hasProcessedEvent(String eventId) {
        return events.findById(digest(eventId)).map(receipt -> {
            if (!receipt.getEventId().equals(eventId)) {
                throw new CatalogSnapshotException(SnapshotFailureKind.TERMINAL, "EVENT_ID_DIGEST_CONFLICT");
            }
            return true;
        }).orElse(false);
    }

    private boolean hasRejectedRecord(RejectedCatalogRecord rejection) {
        return rejections.existsById(key(rejection));
    }

    private void receipt(CatalogSyncStateEntity state, CatalogNotification notification) {
        if (state.getAppliedVersion() == null || state.getAppliedVersion() < notification.newVersion()) {
            throw new CatalogSnapshotException(SnapshotFailureKind.TEMPORARY, "NOTIFICATION_NOT_COVERED");
        }
        if (!hasProcessedEvent(notification.eventId())) {
            events.saveAndFlush(new CatalogProcessedEventEntity(digest(notification.eventId()),
                    notification.eventId(), notification.newVersion(), clock.instant()));
        }
    }

    private CatalogSyncStateEntity locked() {
        return states.lockState().orElseThrow();
    }

    private static void requireBase(CatalogSyncStateEntity state, long version) {
        if (!Objects.equals(state.getAppliedVersion(), version)) {
            throw new CatalogSnapshotException(SnapshotFailureKind.TEMPORARY, "CATALOG_BASE_CHANGED");
        }
    }

    private static CatalogDiscontinuityException missingReference() {
        return new CatalogDiscontinuityException(CatalogRecoveryReason.INVALID_REFERENCES);
    }

    private static CatalogRejectedRecordKey key(RejectedCatalogRecord value) {
        return new CatalogRejectedRecordKey(value.topic(), value.partition(), value.offset());
    }

    private static byte[] digest(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException _) {
            throw new IllegalStateException("SHA256_NOT_AVAILABLE");
        }
    }

    private static <T> T storage(Supplier<T> operation) {
        try {
            return operation.get();
        } catch (CatalogSnapshotException | CatalogDiscontinuityException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw CatalogStorageFailureMapper.translate(failure);
        }
    }

    private <T> T read(Supplier<T> operation) {
        return storage(() -> transactions.read(operation));
    }

    private <T> T write(Supplier<T> operation) {
        return storage(() -> transactions.write(operation));
    }

    private void writeVoid(Runnable operation) {
        write(() -> {
            operation.run();
            return null;
        });
    }
}
