package com.prog2.catalog.synchronization.domain.exception;

/** El incremental no puede continuar de forma segura: hace falta reconstruir con snapshot. */
public class CatalogDiscontinuityException extends SynchronizationException {
    public CatalogDiscontinuityException(String code) {
        super(code);
    }
}
