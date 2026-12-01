package com.prog2.catalog.synchronization.infrastructure.persistence.adapter;

import lombok.extern.slf4j.Slf4j;
import lombok.RequiredArgsConstructor;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import java.util.function.Supplier;
import com.prog2.catalog.synchronization.domain.exception.CatalogReadException;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogQueryRepository;
import com.prog2.catalog.synchronization.domain.model.*;
import com.prog2.catalog.synchronization.infrastructure.persistence.mapper.CatalogSnapshotPersistenceMapper;
import com.prog2.catalog.synchronization.infrastructure.persistence.repository.*;
import com.prog2.catalog.synchronization.infrastructure.persistence.specification.ProfessionalSpecifications;

/** Lee la metadata y las filas desde la misma instantánea SQL. */
@Component
@Slf4j
@RequiredArgsConstructor
public final class JpaCatalogQueryAdapter implements CatalogQueryRepository {
    private final JpaCatalogSyncStateRepository states;
    private final JpaProfessionalRepository professionals;
    private final JpaWeeklyScheduleRepository schedules;
    private final JpaProfessionalCategoryRepository categories;
    private final CatalogSnapshotPersistenceMapper mapper;
    private final CatalogTransactions transactions;

    @Override
    public CatalogSearchView search(ProfessionalSearchCriteria criteria) {
        return read(() -> {
            CatalogState state = state();
            if (!state.hasCopy()) {
                    return new CatalogSearchView(state, List.of(), 0);
            }
            var page = professionals.findAll(ProfessionalSpecifications.matching(criteria),
                            PageRequest.of(criteria.page(), criteria.size(),
                                            Sort.by("lastName", "firstName", "id")));
            var ids = page.getContent().stream().map(value -> value.getCategoryId()).distinct().toList();
            var byId = categories.findAllById(ids).stream().map(mapper::toDomain)
                            .collect(Collectors.toMap(ProfessionalCategory::id, Function.identity()));
            var entries = page.getContent().stream()
                            .map(value -> new ProfessionalSearchEntry(mapper.toDomain(value),
                                            Objects.requireNonNull(byId.get(value.getCategoryId()),
                                                            "CATALOG_CATEGORY_UNAVAILABLE")))
                            .toList();
            return new CatalogSearchView(state, entries, page.getTotalElements());
        });
    }

    @Override
    public CatalogCategoriesView readCategories() {
        return read(() -> {
            CatalogState state = state();
            var content = state.hasCopy()
                            ? categories.findAll(Sort.by("name", "id")).stream().map(mapper::toDomain).toList()
                            : List.<ProfessionalCategory>of();
            return new CatalogCategoriesView(state, content);
        });
    }

    @Override
    public CatalogReadView readProfessional(long professionalId) {
        return read(() -> {
            CatalogState state = state();
            var professional = professionals.findById(professionalId).map(mapper::toDomain);
            List<WeeklySchedule> weekly = professional.isEmpty() ? List.of()
                            : schedules.findByProfessionalId(professionalId)
                                            .stream().map(mapper::toDomain)
                                            .sorted(Comparator.comparing(WeeklySchedule::dayOfWeek)
                                                            .thenComparing(WeeklySchedule::startTime)
                                                            .thenComparingLong(WeeklySchedule::id))
                                            .toList();
            return new CatalogReadView(state, professional, weekly);
        });
    }

    @Override
    public CatalogState readState() {
        return read(this::state);
    }

    private CatalogState state() {
        return mapper.toDomain(states.findById(1L).orElseThrow());
    }

    private <T> T read(Supplier<T> operation) {
        try {
            return transactions.query(operation);
        } catch (RuntimeException _) {
            log.warn("Catalog read unavailable: CATALOG_UNAVAILABLE");
            throw new CatalogReadException();
        }
    }
}
