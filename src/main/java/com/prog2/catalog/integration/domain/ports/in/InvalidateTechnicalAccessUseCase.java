package com.prog2.catalog.integration.domain.ports.in;

/** Descarta un JWT que cátedra rechazó. El próximo pedido inicia otra sesión. */
public interface InvalidateTechnicalAccessUseCase {
    void invalidate();
}
