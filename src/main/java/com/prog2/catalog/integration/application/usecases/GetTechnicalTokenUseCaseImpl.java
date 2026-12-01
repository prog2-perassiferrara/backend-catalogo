package com.prog2.catalog.integration.application.usecases;

import com.prog2.catalog.integration.domain.model.TechnicalAccess;
import com.prog2.catalog.integration.domain.ports.in.GetTechnicalTokenUseCase;
import com.prog2.catalog.integration.domain.ports.out.CentralIntegrationGateway;
import com.prog2.catalog.integration.domain.ports.out.IntegrationSessionRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Reutiliza la sesión vigente. Si falta o venció, inicia una sola aunque la pidan varios a la vez. */
@Component
@RequiredArgsConstructor
public class GetTechnicalTokenUseCaseImpl implements GetTechnicalTokenUseCase {
    private final IntegrationSessionRepository sessions;
    private final CentralIntegrationGateway central;
    private final Clock clock;

    @Override
    public synchronized String getToken() {
        return sessions.find().filter(access -> access.isUsable(clock.instant()))
                .orElseGet(this::authenticate).token();
    }

    private TechnicalAccess authenticate() {
        var access = central.authenticate();
        sessions.save(access);
        return access;
    }
}
