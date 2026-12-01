package com.prog2.catalog.synchronization.infrastructure.client.mapper;

import com.prog2.catalog.synchronization.domain.model.CatalogData;
import com.prog2.catalog.synchronization.domain.model.Professional;
import com.prog2.catalog.synchronization.domain.model.ProfessionalCategory;
import com.prog2.catalog.synchronization.domain.model.WeeklySchedule;
import com.prog2.catalog.synchronization.infrastructure.client.dto.CatalogSnapshotResponse;
import com.prog2.catalog.synchronization.infrastructure.client.dto.ProfessionalCategoryResponse;
import com.prog2.catalog.synchronization.infrastructure.client.dto.ProfessionalResponse;
import com.prog2.catalog.synchronization.infrastructure.client.dto.WeeklyScheduleResponse;
import org.springframework.stereotype.Component;

/**
 * Traduce al dominio los datos de REST y de Redis, que usan el mismo formato. Si falta un número o un
 * booleano obligatorio lanza NullPointerException. Los demás obligatorios los exige la base.
 */
@Component
public class CatalogSnapshotResponseMapper {
    public CatalogData toDomain(CatalogSnapshotResponse value) {
        return new CatalogData(value.snapshotVersion(),
                value.professionalCategories().stream().map(this::toDomain).toList(),
                value.professionals().stream().map(this::toDomain).toList(),
                value.weeklySchedules().stream().map(this::toDomain).toList());
    }

    public ProfessionalCategory toDomain(ProfessionalCategoryResponse value) {
        return new ProfessionalCategory(value.id(), value.name(), value.description(), value.enabled(),
                value.createdAt(), value.updatedAt());
    }

    public Professional toDomain(ProfessionalResponse value) {
        return new Professional(value.id(), value.categoryId(), value.firstName(), value.lastName(),
                value.enabled(), value.createdAt(), value.updatedAt());
    }

    public WeeklySchedule toDomain(WeeklyScheduleResponse value) {
        return new WeeklySchedule(value.id(), value.professionalId(), value.dayOfWeek(), value.startTime(),
                value.endTime(), value.slotDurationMinutes(), value.enabled(), value.createdAt(), value.updatedAt());
    }
}
