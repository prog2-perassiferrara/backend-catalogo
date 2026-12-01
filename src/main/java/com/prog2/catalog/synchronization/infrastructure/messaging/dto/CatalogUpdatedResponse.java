package com.prog2.catalog.synchronization.infrastructure.messaging.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Evento CatalogUpdated v1. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CatalogUpdatedResponse(String eventId, String eventType, Long newVersion, Integer schemaVersion) {
    public boolean isValid() {
        return eventId != null && !eventId.isBlank() && eventId.length() <= 255 && newVersion != null
                && "CatalogUpdated".equals(eventType) && Integer.valueOf(1).equals(schemaVersion);
    }
}
