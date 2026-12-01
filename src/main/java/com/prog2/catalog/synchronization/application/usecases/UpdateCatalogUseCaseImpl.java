package com.prog2.catalog.synchronization.application.usecases;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.prog2.catalog.synchronization.application.service.CatalogSynchronizationGuard;
import com.prog2.catalog.synchronization.domain.enums.*;
import com.prog2.catalog.synchronization.domain.exception.CatalogDiscontinuityException;
import com.prog2.catalog.synchronization.domain.exception.CatalogSnapshotException;
import com.prog2.catalog.synchronization.domain.model.*;
import com.prog2.catalog.synchronization.domain.ports.in.SynchronizeCatalogUseCase;
import com.prog2.catalog.synchronization.domain.ports.in.UpdateCatalogUseCase;
import com.prog2.catalog.synchronization.domain.ports.out.*;

/** Decide entre continuar la copia y reconstruirla. El monitor y Kafka comparten el mismo plazo. */
@Slf4j
@RequiredArgsConstructor
public class UpdateCatalogUseCaseImpl implements UpdateCatalogUseCase {
    public record RetrySettings(Duration delay, Duration cooldown) { }

    private final CatalogChangesGateway changes;
    private final CatalogUpdateRepository repository;
    private final SynchronizeCatalogUseCase snapshots;
    private final TechnicalAccessGateway access;
    private final Clock clock;
    private final RetrySettings retry;
    private final CatalogSynchronizationGuard lock;
    private CatalogRecoveryReason recovery;
    private Instant nextAttempt;
    private CatalogUpdateResult stopped;

    @Override
    public CatalogUpdateResult process(CatalogNotification notification) {
        return execute(notification);
    }

    @Override
    public SynchronizationResult check() {
        var result = execute(null);
        return new SynchronizationResult(result.phase(), 0, result.safeDiagnostic(), result.failureKind(), result.retryAt());
    }

    @Override
    public CatalogUpdateResult reject(RejectedCatalogRecord rejection) {
        if (!lock.trySynchronize()) return busy();
        try {
            if (stopped != null) return stopped;
            access.getToken();
            if (!repository.isRejected(rejection)) repository.recordRejection(rejection);
            return recorded("CATALOG_RECORD_REJECTED");
        } catch (CatalogSnapshotException failure) {
            return failed(failure);
        } finally {
            lock.endSynchronization();
        }
    }

    private CatalogUpdateResult execute(CatalogNotification notification) {
        if (!lock.trySynchronize()) return busy();
        try {
            if (stopped != null) return stopped;
            access.getToken();
            if (notification != null && repository.isProcessed(notification.eventId()))
                return recorded("CATALOG_DUPLICATE");
            var state = repository.getState();
            if (notification != null && state.hasCopy() && state.appliedVersion() >= notification.newVersion()) {
                repository.recordCovered(notification);
                return recorded("CATALOG_EVENT_COVERED");
            }
            if (nextAttempt != null && clock.instant().isBefore(nextAttempt))
                return waiting("CATALOG_RETRY_WAIT", nextAttempt);
            lock.requireVerification();
            if (Thread.currentThread().isInterrupted())
                throw new CatalogSnapshotException(SnapshotFailureKind.TEMPORARY, "CATALOG_INTERRUPTED");

            if (!state.hasCopy() && recovery == null) recovery = CatalogRecoveryReason.NO_CONFIRMED_COPY;
            if (recovery != null) return rebuild(notification);
            try {
                return incremental(state, notification);
            } catch (CatalogDiscontinuityException discontinuity) {
                recovery = discontinuity.reason();
                return rebuild(notification);
            }
        } catch (CatalogSnapshotException failure) {
            return failed(failure);
        } finally {
            lock.endSynchronization();
        }
    }

    private CatalogUpdateResult rebuild(CatalogNotification notification) {
        var result = snapshots.synchronize();
        if (result.phase() == SynchronizationPhase.SNAPSHOT_APPLIED) {
            recovery = null;
            nextAttempt = null;
            if (notification != null) return covered(notification, repository.getState());
            return new CatalogUpdateResult(result.phase(), false, null, result.safeDiagnostic(), null);
        }
        if (result.phase() == SynchronizationPhase.BUSY) return busy();
        var kind = result.failureKind();
        if (kind == SnapshotFailureKind.UNAUTHORIZED || kind == SnapshotFailureKind.TERMINAL)
            return failed(new CatalogSnapshotException(kind, result.safeDiagnostic()));
        nextAttempt = clock.instant().plus(retry.cooldown());
        var code = "RECOVERY_" + recovery.name();
        repository.report(SynchronizationPhase.RECOVERY_WAITING, code);
        return waiting(code, nextAttempt);
    }

    private CatalogUpdateResult incremental(CatalogState state, CatalogNotification notification) {
        repository.report(SynchronizationPhase.IN_PROGRESS, "CATALOG_UPDATE_IN_PROGRESS");
        var batch = changes.readSince(state.appliedVersion());
        batch.validate();
        if (notification != null && notification.newVersion() > batch.publication().currentVersion()) {
            nextAttempt = clock.instant().plus(retry.delay());
            return waiting("NOTIFICATION_AHEAD_OF_PUBLICATION", nextAttempt);
        }
        if (Thread.currentThread().isInterrupted())
            throw new CatalogSnapshotException(SnapshotFailureKind.TEMPORARY, "CATALOG_INTERRUPTED");

        var saved = batch.baseVersion() == batch.publication().currentVersion()
                ? repository.checked(batch.publication()) : apply(batch, notification);
        nextAttempt = null;
        lock.confirmVerification();
        return covered(notification, saved);
    }

    private CatalogState apply(CatalogChangesBatch batch, CatalogNotification notification) {
        var runId = UUID.randomUUID();
        try {
            var state = repository.apply(runId, batch, notification);
            log.info("Catalog update applied: version {} -> {}", batch.baseVersion(), state.appliedVersion());
            return state;
        } catch (CatalogSnapshotException failure) {
            if (failure.kind() != SnapshotFailureKind.UNCERTAIN) throw failure;
            // Un commit incierto se verifica en una lectura nueva. Un reintento posterior empieza desde MySQL.
            try {
                var state = repository.getState();
                if (runId.equals(state.appliedRunId())) return state;
            } catch (CatalogSnapshotException _) {
                throw new CatalogSnapshotException(SnapshotFailureKind.UNCERTAIN, "CATALOG_COMMIT_UNVERIFIED");
            }
            throw failure;
        }
    }

    private CatalogUpdateResult covered(CatalogNotification notification, CatalogState state) {
        if (notification != null) {
            if (state.appliedVersion() < notification.newVersion())
                return waiting("NOTIFICATION_NOT_COVERED", clock.instant().plus(retry.delay()));
            repository.recordCovered(notification);
        }
        return new CatalogUpdateResult(state.phase(), notification != null, null, "CATALOG_CHECKED", null);
    }

    private CatalogUpdateResult failed(CatalogSnapshotException failure) {
        lock.requireVerification();
        nextAttempt = clock.instant().plus(retry.cooldown());
        if (failure.kind() == SnapshotFailureKind.UNAUTHORIZED) access.invalidate();
        var phase = failure.kind() == SnapshotFailureKind.UNCERTAIN
                ? SynchronizationPhase.UNVERIFIABLE : SynchronizationPhase.FAILED;
        var result = new CatalogUpdateResult(phase, false, nextAttempt, failure.getMessage(), failure.kind());
        if (result.terminal()) stopped = result;
        try {
            repository.report(phase, failure.getMessage());
        } catch (CatalogSnapshotException _) {
            return new CatalogUpdateResult(SynchronizationPhase.UNVERIFIABLE, false, nextAttempt,
                    "CATALOG_RESULT_NOT_PERSISTED",
                    result.terminal() ? result.failureKind() : SnapshotFailureKind.UNCERTAIN);
        }
        return result;
    }

    private CatalogUpdateResult busy() {
        return waiting("CATALOG_BUSY", clock.instant().plus(retry.delay()));
    }

    private static CatalogUpdateResult waiting(String code, Instant next) {
        return new CatalogUpdateResult(SynchronizationPhase.RECOVERY_WAITING, false, next, code, SnapshotFailureKind.TEMPORARY);
    }

    private CatalogUpdateResult recorded(String code) {
        return new CatalogUpdateResult(repository.getState().phase(), true, null, code, null);
    }
}
