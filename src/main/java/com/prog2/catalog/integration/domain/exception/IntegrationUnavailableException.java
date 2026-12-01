package com.prog2.catalog.integration.domain.exception;

/** No se puede entregar un JWT técnico utilizable. El motivo no contiene respuestas ni credenciales. */
public class IntegrationUnavailableException extends RuntimeException {
    public IntegrationUnavailableException(String reason) {
        super(reason);
    }
}
