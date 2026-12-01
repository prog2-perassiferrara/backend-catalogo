package com.prog2.catalog.synchronization.infrastructure.client.adapter;

import com.prog2.catalog.synchronization.domain.exception.SynchronizationException;
import com.prog2.catalog.synchronization.domain.model.CatalogData;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogSnapshotGateway;
import com.prog2.catalog.synchronization.domain.ports.out.TechnicalAccessGateway;
import com.prog2.catalog.synchronization.infrastructure.client.dto.CatalogSnapshotResponse;
import com.prog2.catalog.synchronization.infrastructure.client.mapper.CatalogSnapshotResponseMapper;
import java.time.Duration;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

/** Descarga el snapshot por REST con el JWT técnico. */
@Component
@RequiredArgsConstructor
public class WebClientCatalogSnapshotAdapter implements CatalogSnapshotGateway {
    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    private final WebClient centralClient;
    private final CatalogSnapshotResponseMapper mapper;
    private final TechnicalAccessGateway access;

    @Override
    public CatalogData fetch(String token) {
        try {
            var response = centralClient.get().uri("/api/synchronization/snapshot")
                    .headers(headers -> headers.setBearerAuth(token))
                    .retrieve().bodyToMono(CatalogSnapshotResponse.class).blockOptional(TIMEOUT).orElseThrow();
            return mapper.toDomain(response);
        } catch (WebClientResponseException rejected) {
            int status = rejected.getStatusCode().value();
            if (status == 401) access.invalidate();
            throw new SynchronizationException("SNAPSHOT_HTTP_" + status);
        } catch (IllegalArgumentException | NullPointerException _) {
            throw new SynchronizationException("SNAPSHOT_INVALID");
        } catch (RuntimeException _) {
            throw new SynchronizationException("SNAPSHOT_UNAVAILABLE");
        }
    }
}
