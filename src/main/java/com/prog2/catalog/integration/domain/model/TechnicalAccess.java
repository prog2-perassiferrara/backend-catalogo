package com.prog2.catalog.integration.domain.model;

import java.time.Instant;

/** JWT técnico de cátedra y su vencimiento, si el token lo informa. */
public record TechnicalAccess(String token, Instant expiresAt) {
    public boolean isUsable(Instant now) {
        return expiresAt == null || now.isBefore(expiresAt);
    }

    @Override
    public String toString() {
        return "TechnicalAccess[expiresAt=" + expiresAt + "]";
    }
}
