package com.prog2.catalog.integration.application.usecases;

import com.prog2.catalog.integration.domain.ports.in.InvalidateTechnicalAccessUseCase;
import com.prog2.catalog.integration.domain.ports.out.IntegrationSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class InvalidateTechnicalAccessUseCaseImpl implements InvalidateTechnicalAccessUseCase {
    private final IntegrationSessionRepository sessions;

    @Override
    public void invalidate() {
        sessions.clear();
    }
}
