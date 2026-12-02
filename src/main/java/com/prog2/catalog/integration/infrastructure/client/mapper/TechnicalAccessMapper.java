package com.prog2.catalog.integration.infrastructure.client.mapper;

import com.nimbusds.jwt.JWTParser;
import com.prog2.catalog.integration.domain.exception.IntegrationUnavailableException;
import com.prog2.catalog.integration.domain.model.TechnicalAccess;
import java.text.ParseException;
import org.springframework.stereotype.Component;

/** Traduce el JWT técnico del login de cátedra al dominio, con su vencimiento. */
@Component
public class TechnicalAccessMapper {
    /** Lee el vencimiento sin verificar la firma: quien valida el JWT técnico es cátedra. */
    public TechnicalAccess toDomain(String token) {
        try {
            var expiration = JWTParser.parse(token).getJWTClaimsSet().getExpirationTime();
            return new TechnicalAccess(token, expiration == null ? null : expiration.toInstant());
        } catch (ParseException | RuntimeException _) {
            throw new IntegrationUnavailableException("INVALID_TECHNICAL_TOKEN");
        }
    }
}
