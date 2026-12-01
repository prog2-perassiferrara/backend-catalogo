package com.prog2.catalog.integration.infrastructure.startup;

import com.prog2.catalog.integration.domain.exception.IntegrationUnavailableException;
import com.prog2.catalog.integration.domain.ports.in.GetTechnicalTokenUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Inicia la sesión técnica al arrancar. Si falla, se vuelve a intentar cuando alguien la necesite. */
@Slf4j
@Component
@RequiredArgsConstructor
public class TechnicalAccessInitializer {
    private final GetTechnicalTokenUseCase tokens;

    @EventListener(ApplicationReadyEvent.class)
    public void initialize() {
        try {
            tokens.getToken();
            log.info("Technical access available");
        } catch (IntegrationUnavailableException failure) {
            log.warn("Technical access unavailable: {}", failure.getMessage());
        }
    }
}
