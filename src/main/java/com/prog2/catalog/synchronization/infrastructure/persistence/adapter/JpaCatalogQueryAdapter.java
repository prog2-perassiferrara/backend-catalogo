package com.prog2.catalog.synchronization.infrastructure.persistence.adapter;

import lombok.RequiredArgsConstructor;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.prog2.catalog.synchronization.infrastructure.persistence.entity.CatalogSyncStateEntity;
import com.prog2.catalog.synchronization.infrastructure.persistence.entity.ProfessionalEntity;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogQueryRepository;
import com.prog2.catalog.synchronization.domain.model.*;
import com.prog2.catalog.synchronization.infrastructure.persistence.mapper.CatalogSnapshotPersistenceMapper;
import com.prog2.catalog.synchronization.infrastructure.persistence.repository.*;
import com.prog2.catalog.synchronization.infrastructure.persistence.specification.ProfessionalSpecifications;

/** Lee el estado y los datos en la misma transacción. MySQL usa REPEATABLE READ: no se mezclan dos versiones. */
@Component
@RequiredArgsConstructor
public class JpaCatalogQueryAdapter implements CatalogQueryRepository {
    private final JpaCatalogSyncStateRepository states;
    private final JpaProfessionalRepository professionals;
    private final JpaWeeklyScheduleRepository schedules;
    private final JpaProfessionalCategoryRepository categories;
    private final CatalogSnapshotPersistenceMapper mapper;

    @Override
    @Transactional(readOnly = true)
    public CatalogSearchView search(ProfessionalSearchCriteria criteria) {
        var state = state();
        if (!state.hasCopy()) return new CatalogSearchView(state, List.of(), 0);
        var page = professionals.findAll(ProfessionalSpecifications.matching(criteria),
                PageRequest.of(criteria.page(), criteria.size(), Sort.by("lastName", "firstName", "id")));
        var categoryIds = page.map(ProfessionalEntity::getCategoryId).toSet();
        var byId = categories.findAllById(categoryIds).stream().map(mapper::toDomain)
                .collect(Collectors.toMap(ProfessionalCategory::id, Function.identity()));
        var entries = page.map(row -> new ProfessionalSearchEntry(
                mapper.toDomain(row), byId.get(row.getCategoryId()))).getContent();
        return new CatalogSearchView(state, entries, page.getTotalElements());
    }

    @Override
    @Transactional(readOnly = true)
    public CatalogCategoriesView readCategories() {
        var content = categories.findAll(Sort.by("name", "id")).stream().map(mapper::toDomain).toList();
        return new CatalogCategoriesView(state(), content);
    }

    @Override
    @Transactional(readOnly = true)
    public CatalogReadView readProfessional(long professionalId) {
        var professional = professionals.findById(professionalId).map(mapper::toDomain);
        var weekly = schedules.findByProfessionalId(professionalId).stream().map(mapper::toDomain)
                .sorted(Comparator.comparing(WeeklySchedule::dayOfWeek)
                        .thenComparing(WeeklySchedule::startTime).thenComparingLong(WeeklySchedule::id))
                .toList();
        return new CatalogReadView(state(), professional, weekly);
    }

    @Override
    @Transactional(readOnly = true)
    public CatalogState readState() {
        return state();
    }

    private CatalogState state() {
        return mapper.toDomain(states.findById(CatalogSyncStateEntity.SINGLE_ROW).orElseThrow());
    }
}
