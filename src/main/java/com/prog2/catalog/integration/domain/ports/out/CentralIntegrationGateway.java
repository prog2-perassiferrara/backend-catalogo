package com.prog2.catalog.integration.domain.ports.out;

import com.prog2.catalog.integration.domain.model.TechnicalAccess;

/** Login técnico ante cátedra. */
public interface CentralIntegrationGateway {
    /**
     * Inicia sesión y comprueba que la integración sea la esperada y esté aprovisionada.
     *
     * @throws com.prog2.catalog.integration.domain.exception.IntegrationUnavailableException si no se
     *     obtiene un acceso utilizable
     */
    TechnicalAccess authenticate();
}
