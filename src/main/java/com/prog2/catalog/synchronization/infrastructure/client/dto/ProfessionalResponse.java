package com.prog2.catalog.synchronization.infrastructure.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ProfessionalResponse(Long id, Long categoryId, String firstName, String lastName,
        Boolean enabled, Instant createdAt, Instant updatedAt) {}
