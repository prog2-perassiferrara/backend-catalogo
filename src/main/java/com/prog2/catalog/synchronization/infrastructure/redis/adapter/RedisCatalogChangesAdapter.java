package com.prog2.catalog.synchronization.infrastructure.redis.adapter;

import com.prog2.catalog.synchronization.domain.exception.CatalogDiscontinuityException;
import com.prog2.catalog.synchronization.domain.exception.SynchronizationException;
import com.prog2.catalog.synchronization.domain.model.CatalogData;
import com.prog2.catalog.synchronization.domain.model.CatalogVersions;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogChangesGateway;
import com.prog2.catalog.synchronization.infrastructure.client.dto.ProfessionalCategoryResponse;
import com.prog2.catalog.synchronization.infrastructure.client.dto.ProfessionalResponse;
import com.prog2.catalog.synchronization.infrastructure.client.dto.WeeklyScheduleResponse;
import com.prog2.catalog.synchronization.infrastructure.client.mapper.CatalogSnapshotResponseMapper;
import com.prog2.catalog.synchronization.infrastructure.redis.dto.CatalogChangeSetResponse;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/** Lee el historial publicado por cátedra. changes:{version} trae IDs y los hashes, su estado vigente. */
@Component
public class RedisCatalogChangesAdapter implements CatalogChangesGateway {
    private final StringRedisTemplate redis;
    private final JsonMapper json;
    private final CatalogSnapshotResponseMapper mapper;
    private final String prefix;

    public RedisCatalogChangesAdapter(StringRedisTemplate redis, JsonMapper json,
            CatalogSnapshotResponseMapper mapper, @Value("${CATALOG_REDIS_NAMESPACE}") String namespace) {
        this.redis = redis;
        this.json = json;
        this.mapper = mapper;
        // Cátedra asigna el namespace como patrón, por ejemplo catedra:sync:*
        this.prefix = namespace.replaceFirst(":?\\*?$", "") + ":";
    }

    @Override
    public CatalogVersions findVersions() {
        return read(() -> {
            var metadata = redis.<String, String>opsForHash()
                    .multiGet(prefix + "metadata", List.of("currentVersion", "oldestAvailableVersion"));
            return new CatalogVersions(Long.parseLong(metadata.get(0)), Long.parseLong(metadata.get(1)));
        });
    }

    @Override
    public CatalogData findChanges(long version) {
        return read(() -> {
            var body = redis.opsForValue().get(prefix + "changes:" + version);
            if (body == null) throw new CatalogDiscontinuityException("CHANGE_MISSING");
            var ids = json.readValue(body, CatalogChangeSetResponse.class).changes();
            return new CatalogData(version,
                    find("professional-categories", ids.professionalCategories(), ProfessionalCategoryResponse.class)
                            .stream().map(mapper::toDomain).toList(),
                    find("professionals", ids.professionals(), ProfessionalResponse.class)
                            .stream().map(mapper::toDomain).toList(),
                    find("weekly-schedules", ids.weeklySchedules(), WeeklyScheduleResponse.class)
                            .stream().map(mapper::toDomain).toList());
        });
    }

    private <T> List<T> find(String hash, List<Long> ids, Class<T> type) {
        if (ids.isEmpty()) return List.of();
        var fields = ids.stream().map(String::valueOf).toList();
        return redis.<String, String>opsForHash().multiGet(prefix + hash, fields).stream()
                .map(body -> json.readValue(body, type)).toList();
    }

    /** Distingue Redis caído, que se reintenta, de datos faltantes o inválidos, que exigen un snapshot. */
    private static <T> T read(Supplier<T> operation) {
        try {
            return operation.get();
        } catch (CatalogDiscontinuityException discontinuity) {
            throw discontinuity;
        } catch (DataAccessException _) {
            throw new SynchronizationException("REDIS_UNAVAILABLE");
        } catch (RuntimeException _) {
            throw new CatalogDiscontinuityException("INVALID_PUBLICATION");
        }
    }
}
