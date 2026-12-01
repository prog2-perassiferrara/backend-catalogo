package com.prog2.catalog.synchronization.domain.model;

import java.util.List;

/** Datos de una versión: la copia completa en un snapshot, o solo lo que cambió en un incremento. */
public record CatalogData(long version, List<ProfessionalCategory> categories,
        List<Professional> professionals, List<WeeklySchedule> schedules) {
    public CatalogData {
        categories = List.copyOf(categories);
        professionals = List.copyOf(professionals);
        schedules = List.copyOf(schedules);
    }
}
