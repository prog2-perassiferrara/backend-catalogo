package com.prog2.catalog.synchronization.infrastructure.redis.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/** IDs afectados por una versión. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CatalogChangeSetResponse(Long version, Changes changes) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Changes(List<Long> professionalCategories, List<Long> professionals, List<Long> weeklySchedules) {}
}
