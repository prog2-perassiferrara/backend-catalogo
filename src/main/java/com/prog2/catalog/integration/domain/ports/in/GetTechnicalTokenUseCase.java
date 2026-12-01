package com.prog2.catalog.integration.domain.ports.in;

/** Entrega el JWT técnico. Es un secreto entre backends y nunca llega a Android. */
public interface GetTechnicalTokenUseCase {
    /**
     * @return token de la sesión vigente, o de una nueva si todavía no hay
     * @throws com.prog2.catalog.integration.domain.exception.IntegrationUnavailableException si cátedra
     *     no permite obtenerlo
     */
    String getToken();
}
