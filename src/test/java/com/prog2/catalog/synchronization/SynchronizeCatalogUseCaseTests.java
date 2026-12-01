package com.prog2.catalog.synchronization;

import static com.prog2.catalog.synchronization.SnapshotFixtures.data;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

import com.prog2.catalog.synchronization.application.usecases.HandleCatalogUpdatedUseCaseImpl;
import com.prog2.catalog.synchronization.application.usecases.SynchronizeCatalogUseCaseImpl;
import com.prog2.catalog.synchronization.domain.exception.CatalogDiscontinuityException;
import com.prog2.catalog.synchronization.domain.exception.SynchronizationException;
import com.prog2.catalog.synchronization.domain.model.CatalogState;
import com.prog2.catalog.synchronization.domain.model.CatalogVersions;
import com.prog2.catalog.synchronization.domain.ports.in.SynchronizeCatalogUseCase;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogChangesGateway;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogSnapshotGateway;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogSynchronizationRepository;
import com.prog2.catalog.synchronization.domain.ports.out.ProcessedEventRepository;
import com.prog2.catalog.synchronization.domain.ports.out.TechnicalAccessGateway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Decisión entre incrementos y snapshot, con los puertos sustituidos. */
class SynchronizeCatalogUseCaseTests {
    private final CatalogSynchronizationRepository repository = mock();
    private final CatalogChangesGateway changes = mock();
    private final CatalogSnapshotGateway snapshots = mock();
    private final TechnicalAccessGateway access = mock();
    private final SynchronizeCatalogUseCase useCase =
            new SynchronizeCatalogUseCaseImpl(repository, changes, snapshots, access);

    @BeforeEach
    void setup() {
        local(7L);
        published(10, 4);
        when(changes.findChanges(anyLong())).thenAnswer(call -> data(call.getArgument(0)));
        when(access.getToken()).thenReturn("fictional-token");
        when(snapshots.fetch("fictional-token")).thenReturn(data(10));
    }

    private void local(Long version) {
        when(repository.findState()).thenReturn(new CatalogState(version, version, null, null));
    }

    private void published(long current, long oldest) {
        when(changes.findVersions()).thenReturn(new CatalogVersions(current, oldest));
    }

    private void rebuilt() {
        var order = inOrder(snapshots, repository);
        order.verify(snapshots).fetch("fictional-token");
        order.verify(repository).replace(data(10));
        order.verify(repository).markChecked(10);
    }

    @Test
    void withoutACopyItDownloadsTheSnapshot() {
        local(null);
        useCase.synchronize();
        rebuilt();
        verifyNoInteractions(changes);
    }

    @Test
    void appliesTheMissingVersionsInOrder() {
        useCase.synchronize();
        var order = inOrder(repository);
        for (long version = 8; version <= 10; version++) order.verify(repository).apply(data(version));
        order.verify(repository).markChecked(10);
        verifyNoInteractions(snapshots);
    }

    @Test
    void anUpdatedCopyIsOnlyChecked() {
        local(10L);
        useCase.synchronize();
        verify(repository).markChecked(10);
        verify(repository, never()).apply(any());
        verifyNoInteractions(snapshots);
    }

    @ParameterizedTest
    @CsvSource({"3,10,4", "11,10,4"})
    void aVersionOutsideTheWindowRequiresASnapshot(long local, long current, long oldest) {
        local(local);
        published(current, oldest);
        useCase.synchronize();
        rebuilt();
        verify(repository, never()).apply(any());
    }

    @Test
    void theOldestAvailableVersionCanStillContinue() {
        local(4L);
        useCase.synchronize();
        verify(repository).apply(data(5));
        verifyNoInteractions(snapshots);
    }

    @Test
    void aMissingVersionStopsTheIncrementsAndRequiresASnapshot() {
        when(changes.findChanges(9)).thenThrow(new CatalogDiscontinuityException("CHANGE_MISSING"));
        useCase.synchronize();
        verify(repository).apply(data(8));
        verify(repository, never()).apply(data(10));
        rebuilt();
    }

    @Test
    void aSnapshotOlderThanTheOnePublishedIsSavedWithoutBeingCurrent() {
        when(changes.findChanges(8)).thenThrow(new CatalogDiscontinuityException("CHANGE_MISSING"));
        when(snapshots.fetch("fictional-token")).thenReturn(data(9));
        useCase.synchronize();
        verify(repository).replace(data(9));
        verify(repository).markChecked(10);
    }

    @Test
    void redisUnavailableIsAFailureAndNotADiscontinuity() {
        when(changes.findVersions()).thenThrow(new SynchronizationException("REDIS_UNAVAILABLE"));
        assertThatThrownBy(useCase::synchronize).hasMessage("REDIS_UNAVAILABLE");
        verify(repository).markFailed("REDIS_UNAVAILABLE");
        verify(repository, never()).markChecked(anyLong());
        verifyNoInteractions(snapshots);
    }

    @Test
    void aFailedSnapshotIsReportedWithoutMarkingTheCopyAsChecked() {
        local(null);
        when(snapshots.fetch(any())).thenThrow(new SynchronizationException("SNAPSHOT_HTTP_503"));
        assertThatThrownBy(useCase::synchronize).hasMessage("SNAPSHOT_HTTP_503");
        verify(repository).markFailed("SNAPSHOT_HTTP_503");
        verify(repository, never()).replace(any());
    }

    @Test
    void anInvalidSnapshotIsAlsoReported() {
        local(null);
        doThrow(new CatalogDiscontinuityException("INVALID_REFERENCES")).when(repository).replace(any());
        assertThatThrownBy(useCase::synchronize).hasMessage("INVALID_REFERENCES");
        verify(repository).markFailed("INVALID_REFERENCES");
        verify(snapshots, times(1)).fetch(any());
    }

    @Test
    void theEventIsRegisteredOnlyAfterSynchronizing() {
        ProcessedEventRepository events = mock();
        SynchronizeCatalogUseCase synchronization = mock();
        var handler = new HandleCatalogUpdatedUseCaseImpl(events, synchronization);
        doThrow(new SynchronizationException("REDIS_UNAVAILABLE")).doNothing().when(synchronization).synchronize();
        assertThatThrownBy(() -> handler.handle("event-1", 8)).isInstanceOf(SynchronizationException.class);
        verify(events, never()).add(any(), anyLong());
        handler.handle("event-1", 8);
        verify(events).add("event-1", 8);
        when(events.exists("event-1")).thenReturn(true);
        handler.handle("event-1", 8);
        verify(synchronization, times(2)).synchronize();
    }
}
