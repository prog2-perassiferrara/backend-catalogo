package com.prog2.catalog.synchronization.application.usecases;

import lombok.RequiredArgsConstructor;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import com.prog2.catalog.synchronization.application.service.CatalogSynchronizationGuard;

import com.prog2.catalog.synchronization.domain.enums.*;
import com.prog2.catalog.synchronization.domain.exception.CatalogSnapshotException;
import com.prog2.catalog.synchronization.domain.model.*;
import com.prog2.catalog.synchronization.domain.ports.in.SynchronizeCatalogUseCase;
import com.prog2.catalog.synchronization.domain.ports.out.*;

/**
 * Coordina una carga completa. El bloqueo cubre el ciclo completo, no mantiene abierta una transacción.
 * Los intentos del ciclo comparten candidato y runId; HTTP y las pausas ocurren fuera de MySQL.
 */
@RequiredArgsConstructor
public class SynchronizeCatalogUseCaseImpl implements SynchronizeCatalogUseCase {
    private final CatalogSnapshotGateway snapshots;
    private final CatalogSnapshotRepository repository;
    private final TechnicalAccessGateway access;
    private final Clock clock;
    private final int maxAttempts;
    private final Duration retryDelay;
    private final CatalogSynchronizationGuard cycleLock;

    // Entrada de la carga completa. Toma el bloqueo de sincronización y lo libera al terminar.
    @Override
    public SynchronizationResult synchronize() {
        if (!cycleLock.trySynchronize()) {
            return new SynchronizationResult(SynchronizationPhase.BUSY, 0, "SNAPSHOT_BUSY");
        }
        try {
            cycleLock.requireVerification();
            return runCycle(UUID.randomUUID());
        } finally {
            cycleLock.endSynchronization();
        }
    }

    // Ejecuta intentos limitados de una misma carga. Todos comparten un runId y el mismo candidato cuando existe.
    private SynchronizationResult runCycle(UUID runId) {
        CatalogSnapshot candidate = null;
        boolean registered = false;
        boolean uncertain = false;
        int attempts = 0;
        var diagnostic = "SNAPSHOT_INTERRUPTED";
        var kind = SnapshotFailureKind.TEMPORARY;
        while (attempts < maxAttempts && !Thread.currentThread().isInterrupted()) {
            attempts++;
            try {
                if (uncertain) {
                    if (wasApplied(runId)) return applied(attempts);
                    uncertain = false;
                }
                if (!registered) {
                    repository.beginAttempt(runId, clock.instant());
                    registered = true;
                }
                if (candidate == null) {
                    candidate = snapshots.fetch(access.getToken());
                    candidate.validate();
                }
                if (Thread.currentThread().isInterrupted()) break;
                try {
                    repository.replace(runId, candidate);
                } catch (CatalogSnapshotException failure) {
                    uncertain = failure.kind() == SnapshotFailureKind.UNCERTAIN;
                    throw failure;
                }
                return applied(attempts);
            } catch (CatalogSnapshotException failure) {
                diagnostic = failure.getMessage();
                kind = failure.kind();
                if (kind == SnapshotFailureKind.UNAUTHORIZED) access.invalidate();
                if (kind != SnapshotFailureKind.TEMPORARY && kind != SnapshotFailureKind.UNCERTAIN) break;
                if (attempts == maxAttempts) break;
                if (!pause()) {
                    diagnostic = "SNAPSHOT_INTERRUPTED";
                    break;
                }
            }
        }
        if (uncertain) {
            try {
                if (wasApplied(runId)) return applied(attempts);
                uncertain = false;
            } catch (CatalogSnapshotException _) {
                // La relectura falló. El efecto de la escritura sigue sin poder verificarse.
            }
        }
        return finish(runId, uncertain ? SynchronizationPhase.UNVERIFIABLE : SynchronizationPhase.FAILED,
                attempts, diagnostic, kind);
    }

    /** El identificador aplicado distingue un commit confirmado de una escritura incierta. */
    private boolean wasApplied(UUID runId) {
        return runId.equals(repository.getState().appliedRunId());
    }

    private boolean pause() {
        try {
            Thread.sleep(retryDelay);
            return true;
        } catch (InterruptedException _) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    // Guarda el resultado del ciclo y comprueba si quedó aplicada la carga de este runId.
    private SynchronizationResult finish(UUID runId, SynchronizationPhase phase, int attempts, String diagnostic,
            SnapshotFailureKind failureKind) {
        try {
            CatalogState state = repository.finishAttempt(runId, phase, diagnostic);
            if (runId.equals(state.appliedRunId())) {
                return applied(attempts);
            }
        } catch (CatalogSnapshotException _) {
            return new SynchronizationResult(SynchronizationPhase.UNVERIFIABLE, attempts,
                    "SNAPSHOT_RESULT_NOT_PERSISTED", SnapshotFailureKind.UNCERTAIN);
        }
        return new SynchronizationResult(phase, attempts, diagnostic, failureKind);
    }

    // Devuelve el resultado que el arranque puede usar para iniciar el seguimiento incremental.
    private static SynchronizationResult applied(int attempts) {
        return new SynchronizationResult(SynchronizationPhase.SNAPSHOT_APPLIED, attempts, "SNAPSHOT_APPLIED");
    }
}
