package com.prog2.catalog.synchronization.infrastructure.persistence.adapter;

import com.prog2.catalog.synchronization.domain.ports.out.ProcessedEventRepository;
import com.prog2.catalog.synchronization.infrastructure.persistence.entity.ProcessedEventEntity;
import com.prog2.catalog.synchronization.infrastructure.persistence.repository.JpaProcessedEventRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Registra en MySQL los avisos procesados, para reconocerlos también después de un reinicio. */
@Component
@RequiredArgsConstructor
public class JpaProcessedEventAdapter implements ProcessedEventRepository {
    private final JpaProcessedEventRepository events;
    private final Clock clock;

    @Override
    public boolean exists(String eventId) {
        return events.existsById(eventId);
    }

    @Override
    public void add(String eventId, long newVersion) {
        events.save(new ProcessedEventEntity(eventId, newVersion, clock.instant()));
    }
}
