package com.prog2.catalog.integration.infrastructure.client.adapter;

import com.nimbusds.jwt.JWTParser;
import com.prog2.catalog.infrastructure.config.IntegrationProperties;
import com.prog2.catalog.integration.domain.exception.IntegrationUnavailableException;
import com.prog2.catalog.integration.domain.model.TechnicalAccess;
import com.prog2.catalog.integration.domain.ports.out.CentralIntegrationGateway;
import com.prog2.catalog.integration.infrastructure.client.dto.LoginRequest;
import com.prog2.catalog.integration.infrastructure.client.dto.LoginResponse;
import java.text.ParseException;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

/** Login técnico por REST. La respuesta trae el JWT y la integración asignada. */
@Component
@RequiredArgsConstructor
public class WebClientCentralIntegrationAdapter implements CentralIntegrationGateway {
    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private final WebClient centralClient;
    private final IntegrationProperties properties;

    @Override
    public TechnicalAccess authenticate() {
        var response = login();
        var integration = response.integration();
        if (integration == null || !properties.groupId().equals(integration.groupId())) {
            throw new IntegrationUnavailableException("INTEGRATION_MISMATCH");
        }
        if (!"PROVISIONED".equals(integration.provisioningStatus())) {
            throw new IntegrationUnavailableException("INTEGRATION_NOT_PROVISIONED");
        }
        return toDomain(response.token());
    }

    private LoginResponse login() {
        try {
            return centralClient.post().uri("/api/authenticate")
                    .bodyValue(new LoginRequest(properties.username(), properties.password(), true))
                    .retrieve().bodyToMono(LoginResponse.class).blockOptional(TIMEOUT).orElseThrow();
        } catch (WebClientResponseException rejected) {
            throw new IntegrationUnavailableException("CENTRAL_HTTP_" + rejected.getStatusCode().value());
        } catch (RuntimeException _) {
            // Sin causa encadenada: podría contener el cuerpo con el JWT.
            throw new IntegrationUnavailableException("CENTRAL_UNAVAILABLE");
        }
    }

    /** Lee el vencimiento sin verificar la firma: quien valida el JWT técnico es cátedra. */
    private static TechnicalAccess toDomain(String token) {
        try {
            var expiration = JWTParser.parse(token).getJWTClaimsSet().getExpirationTime();
            return new TechnicalAccess(token, expiration == null ? null : expiration.toInstant());
        } catch (ParseException | RuntimeException _) {
            throw new IntegrationUnavailableException("INVALID_TECHNICAL_TOKEN");
        }
    }
}
