package com.prog2.catalog.synchronization;

import com.prog2.catalog.integration.domain.model.TechnicalAccess;
import com.prog2.catalog.synchronization.domain.model.CatalogData;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogSynchronizationRepository;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import com.prog2.catalog.integration.infrastructure.persistence.adapter.InMemoryIntegrationSessionAdapter;
import com.prog2.catalog.security.JwtTestTokens;
import com.prog2.catalog.synchronization.domain.model.*;
import com.prog2.catalog.synchronization.domain.ports.out.*;

/** Datos ficticios compartidos: prepara y observa SQL/sesión reales sin sustituir los casos de consulta. */
class CatalogQueryTestData {
    final CatalogSynchronizationRepository repository;
    final CatalogQueryTestConfiguration.QueryClock clock;
    final InMemoryIntegrationSessionAdapter sessions;
    final JdbcTemplate jdbc;

    CatalogQueryTestData(CatalogSynchronizationRepository repository,
            CatalogQueryTestConfiguration.QueryClock clock, InMemoryIntegrationSessionAdapter sessions,
            JdbcTemplate jdbc) {
        this.repository = repository;
        this.clock = clock;
        this.sessions = sessions;
        this.jdbc = jdbc;
    }

    void reset() {
        clock.set(JwtTestTokens.NOW);
        install(snapshot(7, "Fictional", 30));
        sessions.save(new TechnicalAccess("fictional-central-access", JwtTestTokens.NOW.plusSeconds(3600)));
    }

    void install(CatalogData data) {
        repository.replace(data);
        repository.markChecked(data.version());
    }

    static CatalogData snapshot(long version, String name, int duration) {
        Instant time = SnapshotFixtures.TIME;
        return new CatalogData(version,
                List.of(new ProfessionalCategory(1, "Fictional category", null, true, time, time)),
                List.of(new Professional(101, 1, name, "Professional", false, time, time),
                        new Professional(102, 1, "Empty", "Agenda", true, time, time)),
                List.of(schedule(203, 101, DayOfWeek.SUNDAY, 9, false, duration),
                        schedule(202, 101, DayOfWeek.MONDAY, 10, false, duration),
                        schedule(201, 101, DayOfWeek.MONDAY, 9, true, duration)));
    }

    private static WeeklySchedule schedule(long id, long professional, DayOfWeek day, int hour, boolean enabled, int duration) {
        return new WeeklySchedule(id, professional, day, LocalTime.of(hour, 0), LocalTime.of(hour + 1, 0), duration,
                enabled, SnapshotFixtures.TIME, SnapshotFixtures.TIME);
    }

    /** Fotografía de efectos observables, también detecta cambios inadvertidos de metadata o recibos. */
    List<List<Map<String, Object>>> persisted() {
        return List.of(jdbc.queryForList("SELECT * FROM catalog_sync_state"),
                jdbc.queryForList("SELECT * FROM professional_category ORDER BY id"),
                jdbc.queryForList("SELECT * FROM professional ORDER BY id"),
                jdbc.queryForList("SELECT * FROM weekly_schedule ORDER BY id"),
                jdbc.queryForList("SELECT * FROM processed_event"));
    }
}
