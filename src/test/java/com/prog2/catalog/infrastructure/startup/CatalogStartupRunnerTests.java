package com.prog2.catalog.infrastructure.startup;

import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.prog2.catalog.integration.domain.enums.IntegrationState;
import com.prog2.catalog.integration.domain.enums.AttemptOutcome;
import com.prog2.catalog.integration.domain.model.InitializationResult;
import com.prog2.catalog.integration.domain.ports.in.InvalidateTechnicalAccessUseCase;
import com.prog2.catalog.integration.domain.ports.in.InitializeIntegrationUseCase;
import com.prog2.catalog.integration.application.usecases.InvalidateTechnicalAccessUseCaseImpl;
import com.prog2.catalog.integration.infrastructure.persistence.adapter.InMemoryIntegrationSessionAdapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@Timeout(15)
@ExtendWith(OutputCaptureExtension.class)
class CatalogStartupRunnerTests {

    @Test
    void stopsAfterUnexpectedFailureWithoutExposingDetailsOrStartingAnotherCycle(CapturedOutput output)
            throws Exception {
        var initialize = mock(InitializeIntegrationUseCase.class);
        when(initialize.initialize()).thenThrow(new IllegalStateException("fictional-sensitive-detail"));
        var sessions = new InMemoryIntegrationSessionAdapter();
        var executor = Executors.newSingleThreadExecutor();

        var monitoring = mock(Runnable.class);
        try (var runner = new CatalogStartupRunner(initialize, new InvalidateTechnicalAccessUseCaseImpl(sessions), executor, 3, Duration.ZERO, monitoring)) {
            runner.onApplicationReady();
            // La tarea vacía espera detrás del ciclo en el mismo executor, sin pausas arbitrarias.
            executor.submit(() -> { }).get(5, TimeUnit.SECONDS);
            runner.onApplicationReady();
            executor.submit(() -> { }).get(5, TimeUnit.SECONDS);

            assertThat(sessions.get().state()).isEqualTo(IntegrationState.FAILED);
            verify(initialize).initialize();
            verifyNoInteractions(monitoring);
            assertThat(output).contains("Technical integration initialization failed; recovery requires restart")
                    .doesNotContain("fictional-sensitive-detail");
        }
    }

    @Test
    void waitsForTechnicalAccessAndStartsMonitoringOnlyOnce() throws Exception {
        var initialize = mock(InitializeIntegrationUseCase.class);
        var invalidation = mock(InvalidateTechnicalAccessUseCase.class);
        var monitoring = mock(Runnable.class);
        when(initialize.initialize()).thenReturn(new InitializationResult(AttemptOutcome.RETRYABLE, "PENDING"),
                new InitializationResult(AttemptOutcome.AVAILABLE, "READY"));
        var executor = Executors.newSingleThreadExecutor();
        try (var runner = new CatalogStartupRunner(initialize, invalidation, executor, 3, Duration.ZERO, monitoring)) {
            runner.onApplicationReady();
            executor.submit(() -> { }).get(5, TimeUnit.SECONDS);
            runner.onApplicationReady();
            executor.submit(() -> { }).get(5, TimeUnit.SECONDS);
            var order = inOrder(initialize, monitoring);
            order.verify(initialize, times(2)).initialize();
            order.verify(monitoring).run();
            verifyNoInteractions(invalidation);
        }
    }

    @Test
    void unavailableTechnicalAccessNeverStartsMonitoring() throws Exception {
        var initialize = mock(InitializeIntegrationUseCase.class);
        var invalidation = mock(InvalidateTechnicalAccessUseCase.class);
        var monitoring = mock(Runnable.class);
        when(initialize.initialize()).thenReturn(new InitializationResult(AttemptOutcome.RETRYABLE, "TEMPORARY"));
        var executor = Executors.newSingleThreadExecutor();
        try (var runner = new CatalogStartupRunner(initialize, invalidation, executor, 3, Duration.ZERO, monitoring)) {
            runner.onApplicationReady();
            executor.submit(() -> { }).get(5, TimeUnit.SECONDS);
            verify(initialize, times(3)).initialize();
            verify(invalidation).invalidate();
            verifyNoInteractions(monitoring);
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {1, 2, 4})
    void stopsAtTheConfiguredTechnicalAttemptBudget(int attempts) throws Exception {
        var initialize = mock(InitializeIntegrationUseCase.class);
        var invalidation = mock(InvalidateTechnicalAccessUseCase.class);
        var monitoring = mock(Runnable.class);
        when(initialize.initialize()).thenReturn(new InitializationResult(AttemptOutcome.RETRYABLE, "TEMPORARY"));
        var executor = Executors.newSingleThreadExecutor();
        try (var runner = new CatalogStartupRunner(initialize, invalidation,
                executor, attempts, Duration.ZERO, monitoring)) {
            runner.onApplicationReady();
            executor.submit(() -> { }).get(5, TimeUnit.SECONDS);
            verify(initialize, times(attempts)).initialize();
            verify(invalidation).invalidate();
            verifyNoInteractions(monitoring);
        }
    }

}
