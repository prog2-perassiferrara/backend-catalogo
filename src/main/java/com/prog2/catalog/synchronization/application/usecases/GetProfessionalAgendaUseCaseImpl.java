package com.prog2.catalog.synchronization.application.usecases;

import com.prog2.catalog.synchronization.application.exception.CatalogQueryException;
import com.prog2.catalog.synchronization.domain.enums.CatalogAvailability;
import com.prog2.catalog.synchronization.domain.enums.CatalogQueryFailure;
import com.prog2.catalog.synchronization.domain.model.ProfessionalAgenda;
import com.prog2.catalog.synchronization.domain.ports.in.GetProfessionalAgendaUseCase;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogQueryRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** CU-05. Entrega la agenda solo si la copia está vigente, porque Turnos la usa para reservar. */
@Component
@RequiredArgsConstructor
public class GetProfessionalAgendaUseCaseImpl implements GetProfessionalAgendaUseCase {
    private final CatalogQueryRepository repository;
    private final Clock clock;

    @Override
    public ProfessionalAgenda get(long professionalId) {
        if (professionalId <= 0) throw new CatalogQueryException(CatalogQueryFailure.INVALID_PROFESSIONAL_ID);
        var view = repository.readProfessional(professionalId);
        var status = view.catalog().status(clock.instant());
        if (status.state() != CatalogAvailability.CURRENT) {
            throw new CatalogQueryException(CatalogQueryFailure.CATALOG_NOT_CURRENT);
        }
        var professional = view.professional().orElseThrow(
                () -> new CatalogQueryException(CatalogQueryFailure.PROFESSIONAL_NOT_FOUND));
        return new ProfessionalAgenda(professional, view.weeklySchedules(), status);
    }
}
