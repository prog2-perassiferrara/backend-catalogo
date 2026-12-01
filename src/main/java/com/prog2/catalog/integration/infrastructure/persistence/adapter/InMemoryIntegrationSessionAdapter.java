package com.prog2.catalog.integration.infrastructure.persistence.adapter;

import com.prog2.catalog.integration.domain.model.TechnicalAccess;
import com.prog2.catalog.integration.domain.ports.out.IntegrationSessionRepository;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

/** Guarda la sesión solo en memoria: el JWT técnico no se escribe en la base ni en archivos. */
@Component
public class InMemoryIntegrationSessionAdapter implements IntegrationSessionRepository {
    private final AtomicReference<TechnicalAccess> session = new AtomicReference<>();

    @Override
    public Optional<TechnicalAccess> find() {
        return Optional.ofNullable(session.get());
    }

    @Override
    public void save(TechnicalAccess access) {
        session.set(access);
    }

    @Override
    public void clear() {
        session.set(null);
    }
}
