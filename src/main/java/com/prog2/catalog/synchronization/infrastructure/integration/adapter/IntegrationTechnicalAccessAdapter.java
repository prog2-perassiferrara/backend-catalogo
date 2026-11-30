package com.prog2.catalog.synchronization.infrastructure.integration.adapter;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import com.prog2.catalog.integration.application.exception.IntegrationUnavailableException;
import com.prog2.catalog.integration.domain.ports.in.GetTechnicalTokenUseCase;
import com.prog2.catalog.integration.domain.ports.in.InvalidateTechnicalAccessUseCase;
import com.prog2.catalog.synchronization.domain.enums.SnapshotFailureKind;
import com.prog2.catalog.synchronization.domain.exception.CatalogSnapshotException;
import com.prog2.catalog.synchronization.domain.ports.out.TechnicalAccessGateway;

/**
 * Adapter entre slices aprobado: consume solo puertos públicos de integration.
 * Traduce su indisponibilidad al contrato propio de synchronization, sin leer repositorios ajenos.
 */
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
            throw new CatalogSnapshotException(SnapshotFailureKind.UNAUTHORIZED, "TECHNICAL_ACCESS_UNAVAILABLE");
        }
    }

    @Override
    public void invalidate() {
        invalidation.invalidate();
    }

}
