package com.prog2.catalog.synchronization.application.usecases;

import com.prog2.catalog.synchronization.application.exception.CatalogQueryException;
import com.prog2.catalog.synchronization.domain.enums.CatalogQueryFailure;
import com.prog2.catalog.synchronization.domain.model.ProfessionalCategoriesResult;
import com.prog2.catalog.synchronization.domain.ports.in.GetProfessionalCategoriesUseCase;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogQueryRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Lista las categorías de la copia local, con su estado. */
@Component
@RequiredArgsConstructor
public class GetProfessionalCategoriesUseCaseImpl implements GetProfessionalCategoriesUseCase {
    private final CatalogQueryRepository repository;
    private final Clock clock;

    @Override
    public ProfessionalCategoriesResult get() {
        var view = repository.readCategories();
        if (!view.catalog().hasCopy()) {
            throw new CatalogQueryException(CatalogQueryFailure.CATALOG_COPY_UNAVAILABLE);
        }
        return new ProfessionalCategoriesResult(view.content(), view.catalog().status(clock.instant()));
    }
}
