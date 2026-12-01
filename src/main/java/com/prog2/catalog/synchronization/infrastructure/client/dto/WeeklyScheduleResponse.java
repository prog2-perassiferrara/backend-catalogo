package com.prog2.catalog.synchronization.infrastructure.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;

/** Las horas son locales de atención. LocalTime acepta HH:mm y HH:mm:ss. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record WeeklyScheduleResponse(Long id, Long professionalId, DayOfWeek dayOfWeek, LocalTime startTime,
        LocalTime endTime, Integer slotDurationMinutes, Boolean enabled, Instant createdAt, Instant updatedAt) {}
