package com.prog2.catalog.synchronization.application.usecases;

import com.prog2.catalog.synchronization.domain.model.CatalogStatus;
import com.prog2.catalog.synchronization.domain.ports.in.GetCatalogStatusUseCase;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogQueryRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** CU-06. Informa el estado de la copia, también cuando todavía no hay una. */
@Component
@RequiredArgsConstructor
public class GetCatalogStatusUseCaseImpl implements GetCatalogStatusUseCase {
    private final CatalogQueryRepository repository;
    private final Clock clock;

    @Override
    public CatalogStatus get() {
        return repository.readState().status(clock.instant());
    }
}
