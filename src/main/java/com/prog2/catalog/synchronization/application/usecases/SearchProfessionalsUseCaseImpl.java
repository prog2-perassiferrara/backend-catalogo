package com.prog2.catalog.synchronization.application.usecases;

import com.prog2.catalog.synchronization.application.exception.CatalogQueryException;
import com.prog2.catalog.synchronization.domain.enums.CatalogQueryFailure;
import com.prog2.catalog.synchronization.domain.model.ProfessionalSearchCriteria;
import com.prog2.catalog.synchronization.domain.model.ProfessionalSearchResult;
import com.prog2.catalog.synchronization.domain.ports.in.SearchProfessionalsUseCase;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogQueryRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** CU-04. Busca en la copia local. Admite una copia no vigente e informa su estado. */
@Component
@RequiredArgsConstructor
public class SearchProfessionalsUseCaseImpl implements SearchProfessionalsUseCase {
    private final CatalogQueryRepository repository;
    private final Clock clock;

    @Override
    public ProfessionalSearchResult search(ProfessionalSearchCriteria criteria) {
        if (criteria == null || !criteria.isValid()) {
            throw new CatalogQueryException(CatalogQueryFailure.INVALID_SEARCH_CRITERIA);
        }
        var view = repository.search(criteria);
        if (!view.catalog().hasCopy()) {
            throw new CatalogQueryException(CatalogQueryFailure.CATALOG_COPY_UNAVAILABLE);
        }
        return new ProfessionalSearchResult(view.content(), criteria.page(), criteria.size(),
                view.totalElements(), view.catalog().status(clock.instant()));
    }
}
