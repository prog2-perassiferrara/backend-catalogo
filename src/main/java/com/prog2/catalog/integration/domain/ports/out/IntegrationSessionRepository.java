package com.prog2.catalog.integration.domain.ports.out;

import com.prog2.catalog.integration.domain.model.TechnicalAccess;
import java.util.Optional;

/** Sesión técnica actual. */
public interface IntegrationSessionRepository {
    Optional<TechnicalAccess> find();

    void save(TechnicalAccess access);

    void clear();
}
