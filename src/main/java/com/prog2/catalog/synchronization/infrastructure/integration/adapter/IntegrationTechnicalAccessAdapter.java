package com.prog2.catalog.synchronization.infrastructure.integration.adapter;

import com.prog2.catalog.integration.domain.exception.IntegrationUnavailableException;
import com.prog2.catalog.integration.domain.ports.in.GetTechnicalTokenUseCase;
import com.prog2.catalog.integration.domain.ports.in.InvalidateTechnicalAccessUseCase;
import com.prog2.catalog.synchronization.domain.exception.SynchronizationException;
import com.prog2.catalog.synchronization.domain.ports.out.TechnicalAccessGateway;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Comunica los dos slices por los puertos de entrada de integration y traduce su fallo. */
@Component
@RequiredArgsConstructor
public class IntegrationTechnicalAccessAdapter implements TechnicalAccessGateway {
    private final GetTechnicalTokenUseCase tokens;
    private final InvalidateTechnicalAccessUseCase invalidation;

    @Override
    public String getToken() {
        try {
            return tokens.getToken();
        } catch (IntegrationUnavailableException _) {
            throw new SynchronizationException("TECHNICAL_ACCESS_UNAVAILABLE");
        }
    }

    @Override
    public void invalidate() {
        invalidation.invalidate();
    }
}
