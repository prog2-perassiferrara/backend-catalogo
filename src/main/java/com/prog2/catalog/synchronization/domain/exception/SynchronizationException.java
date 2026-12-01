package com.prog2.catalog.synchronization.domain.exception;

/** No se pudo sincronizar. El código se informa en el estado, sin datos de las dependencias. */
public class SynchronizationException extends RuntimeException {
    public SynchronizationException(String code) {
        super(code);
    }
}
