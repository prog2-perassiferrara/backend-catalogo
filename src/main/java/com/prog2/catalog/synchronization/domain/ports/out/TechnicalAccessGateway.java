package com.prog2.catalog.synchronization.domain.ports.out;

/** Acceso técnico a cátedra, que pertenece al slice integration. */
public interface TechnicalAccessGateway {
    /** @throws com.prog2.catalog.synchronization.domain.exception.SynchronizationException si no hay acceso */
    String getToken();

    void invalidate();
}
