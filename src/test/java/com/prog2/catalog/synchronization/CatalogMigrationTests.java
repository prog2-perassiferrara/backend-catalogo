package com.prog2.catalog.synchronization;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/** La migración conserva la versión aplicada y los avisos ya procesados. */
@Testcontainers
class CatalogMigrationTests {
    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.8").withPassword("fictional-migration");

    @Test
    void v4KeepsTheCopyAndTheProcessedEvents() {
        var source = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        var jdbc = new JdbcTemplate(source);
        Flyway.configure().dataSource(source).target("3").load().migrate();
        jdbc.update("UPDATE catalog_sync_state SET applied_version = 640, observed_version = 640 WHERE id = 1");
        jdbc.update("INSERT INTO catalog_processed_event VALUES (UNHEX(SHA2('Event-1', 256)), 'Event-1', 640, NOW(6))");
        Flyway.configure().dataSource(source).load().migrate();
        assertThat(jdbc.queryForObject("SELECT applied_version FROM catalog_sync_state", Long.class)).isEqualTo(640);
        assertThat(jdbc.queryForObject("SELECT last_error FROM catalog_sync_state", String.class)).isNull();
        assertThat(jdbc.queryForList("SELECT event_id FROM processed_event", String.class)).containsExactly("Event-1");
        assertThat(jdbc.queryForList("SELECT event_id FROM processed_event WHERE event_id = 'event-1'")).isEmpty();
    }
}
