package com.prog2.catalog.synchronization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.prog2.catalog.integration.TechnicalIntegrationTestServer;
import com.prog2.catalog.security.JwtTestTokens;
import com.prog2.catalog.synchronization.domain.enums.CatalogAvailability;
import com.prog2.catalog.synchronization.domain.exception.CatalogDiscontinuityException;
import com.prog2.catalog.synchronization.domain.exception.SynchronizationException;
import com.prog2.catalog.synchronization.domain.model.CatalogData;
import com.prog2.catalog.synchronization.domain.model.Professional;
import com.prog2.catalog.synchronization.domain.ports.in.GetCatalogStatusUseCase;
import com.prog2.catalog.synchronization.domain.ports.in.SynchronizeCatalogUseCase;
import com.prog2.catalog.synchronization.domain.ports.out.CatalogSynchronizationRepository;
import com.prog2.catalog.synchronization.infrastructure.scheduling.CatalogSynchronizationScheduler;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestConstructor;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.mysql.MySQLContainer;

/** Aplicación completa con MySQL, Redis y Kafka reales descartables. Cátedra es ficticia. */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@Timeout(60)
class CatalogSynchronizationIntegrationTests {
    private static final String TOPIC = "fictional.catalog";
    private static final String PREFIX = "catedra:sync:";

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4.8").withPassword("fictional-password");

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:8.4.0-alpine").withExposedPorts(6379)
            .withCommand("redis-server", "--requirepass", "fictional-redis-access");

    @Container
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka-native:4.2.1");

    static final TechnicalIntegrationTestServer CENTRAL = central();

    private final SynchronizeCatalogUseCase synchronization;
    private final GetCatalogStatusUseCase status;
    private final CatalogSynchronizationRepository repository;
    private final CatalogSynchronizationScheduler scheduler;
    private final StringRedisTemplate redis;
    private final JdbcTemplate jdbc;

    CatalogSynchronizationIntegrationTests(SynchronizeCatalogUseCase synchronization, GetCatalogStatusUseCase status,
            CatalogSynchronizationRepository repository, CatalogSynchronizationScheduler scheduler,
            StringRedisTemplate redis, JdbcTemplate jdbc) {
        this.synchronization = synchronization;
        this.status = status;
        this.repository = repository;
        this.scheduler = scheduler;
        this.redis = redis;
        this.jdbc = jdbc;
    }

    private static TechnicalIntegrationTestServer central() {
        try {
            return new TechnicalIntegrationTestServer(TechnicalIntegrationTestServer.login(
                    TechnicalIntegrationTestServer.TOKEN, "PROVISIONED"));
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry registry) throws Exception {
        try (var admin = Admin.create(Map.of("bootstrap.servers", KAFKA.getBootstrapServers()))) {
            admin.createTopics(List.of(new NewTopic(TOPIC, 1, (short) 1))).all().get();
        }
        registry.add("DB_HOST", MYSQL::getHost);
        registry.add("DB_PORT", MYSQL::getFirstMappedPort);
        registry.add("DB_NAME", MYSQL::getDatabaseName);
        registry.add("DB_USER", MYSQL::getUsername);
        registry.add("DB_PASSWORD", MYSQL::getPassword);
        registry.add("CATEDRA_BASE_URL", () -> CENTRAL.baseUrl().toString());
        registry.add("CATEDRA_USERNAME", () -> "test-user");
        registry.add("CATEDRA_PASSWORD", () -> TechnicalIntegrationTestServer.PASSWORD);
        registry.add("CATEDRA_GROUP_ID", () -> "test-group");
        registry.add("JWT_PUBLIC_KEY_PATH", JwtTestTokens.PUBLIC_KEY_PATH::toString);
        registry.add("KAFKA_BOOTSTRAP_SERVERS", KAFKA::getBootstrapServers);
        registry.add("KAFKA_CONSUMER_GROUP", () -> "fictional-group");
        registry.add("CATALOG_KAFKA_TOPIC", () -> TOPIC);
        registry.add("CATALOG_REDIS_HOST", REDIS::getHost);
        registry.add("CATALOG_REDIS_PORT", REDIS::getFirstMappedPort);
        registry.add("spring.data.redis.timeout", () -> "1s");
        // Las pruebas disparan la tarea. Solo corre sola al arrancar.
        registry.add("CATALOG_SYNC_INTERVAL", () -> "1h");
    }

    @AfterAll
    static void close() {
        CENTRAL.close();
    }

    @BeforeEach
    void prepare() {
        await().atMost(Duration.ofSeconds(20)).until(() -> repository.findState().hasCopy());
        redis.getConnectionFactory().getConnection().serverCommands().flushAll();
        redis.opsForHash().put(PREFIX + "professional-categories", "1", SnapshotFixtures.category());
        redis.opsForHash().put(PREFIX + "weekly-schedules", "201", SnapshotFixtures.schedule());
        repository.replace(SnapshotFixtures.data(7));
        publish(7, 4);
        synchronization.synchronize();
    }

    /** Publica una versión con el profesional 101 modificado. */
    private void publish(long version, long oldest) {
        redis.opsForHash().put(PREFIX + "professionals", "101", SnapshotFixtures.professional(1, "Redis " + version));
        for (long number = 8; number <= version; number++) {
            redis.opsForValue().set(PREFIX + "changes:" + number, """
                {"version":%d,"changes":{"professionalCategories":[1],"professionals":[101],"weeklySchedules":[201]},
                 "extra":true}""".formatted(number));
        }
        redis.opsForHash().putAll(PREFIX + "metadata",
                Map.of("currentVersion", "" + version, "oldestAvailableVersion", "" + oldest, "publishedAt", "x"));
    }

    private String name() {
        return jdbc.queryForObject("SELECT first_name FROM professional WHERE id = 101", String.class);
    }

    private long version() {
        return repository.findState().appliedVersion();
    }

    private void expect(long version, String name) {
        assertThat(version()).isEqualTo(version);
        assertThat(name()).isEqualTo(name);
        assertThat(status.get().state()).isEqualTo(CatalogAvailability.CURRENT);
    }

    private long snapshotRequests() {
        return CENTRAL.requests().stream()
                .filter(request -> request.path().equals("/api/synchronization/snapshot")).count();
    }

    private void send(String body) {
        try (var producer = new KafkaProducer<>(Map.of("bootstrap.servers", KAFKA.getBootstrapServers()),
                new StringSerializer(), new StringSerializer())) {
            producer.send(new ProducerRecord<>(TOPIC, "key", body));
        }
    }

    private String notify(long version) {
        var id = "event-" + UUID.randomUUID();
        notify(id, version);
        return id;
    }

    private void notify(String id, long version) {
        send("""
            {"eventId":"%s","eventType":"CatalogUpdated","newVersion":%d,"occurredAt":"2026-09-10T13:44:59Z",
             "source":"MANUAL","schemaVersion":1,"futureField":true}""".formatted(id, version));
    }

    private int receipts(String id) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM processed_event WHERE event_id = ?", Integer.class, id);
    }

    @Test
    void theStartupLoadsTheSnapshotWithTheTechnicalToken() {
        var request = CENTRAL.requests().stream()
                .filter(value -> value.path().equals("/api/synchronization/snapshot")).findFirst().orElseThrow();
        assertThat(request.authorization()).isEqualTo("Bearer " + TechnicalIntegrationTestServer.TOKEN);
        assertThat(CENTRAL.requests()).filteredOn(value -> value.path().equals("/api/authenticate")).hasSize(1);
    }

    @Test
    void appliesTheIncrementsPublishedInRedis() {
        long before = snapshotRequests();
        publish(10, 4);
        synchronization.synchronize();
        expect(10, "Redis 10");
        synchronization.synchronize();
        expect(10, "Redis 10");
        assertThat(snapshotRequests()).isEqualTo(before);
    }

    @Test
    void aNotificationSynchronizesAndItsRepetitionHasNoEffect() {
        publish(8, 4);
        var id = notify(8);
        await().atMost(Duration.ofSeconds(20)).until(() -> receipts(id) == 1);
        expect(8, "Redis 8");
        publish(9, 4);
        notify(id, 8);
        var next = notify(9);
        await().atMost(Duration.ofSeconds(20)).until(() -> receipts(next) == 1);
        assertThat(receipts(id)).isEqualTo(1);
        expect(9, "Redis 9");
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-json", "{}",
        "{\"eventId\":\"x\",\"eventType\":\"Other\",\"newVersion\":8,\"schemaVersion\":1}",
        "{\"eventId\":\"x\",\"eventType\":\"CatalogUpdated\",\"newVersion\":8,\"schemaVersion\":2}"})
    void anInvalidMessageIsDiscardedWithoutBlockingTheNext(String body) {
        send(body);
        var id = notify(7);
        await().atMost(Duration.ofSeconds(20)).until(() -> receipts(id) == 1);
        assertThat(receipts("x")).isZero();
    }

    @Test
    void aLostNotificationIsRecoveredByTheScheduledCheck() {
        publish(9, 4);
        scheduler.run();
        expect(9, "Redis 9");
    }

    @Test
    void aNotificationThatCannotBeProcessedIsDeliveredAgain() {
        jdbc.execute("RENAME TABLE catalog_sync_state TO unavailable_state");
        String id;
        try {
            id = notify(8);
            await().pollDelay(Duration.ofSeconds(6)).atMost(Duration.ofSeconds(10)).until(() -> receipts(id) == 0);
        } finally {
            jdbc.execute("RENAME TABLE unavailable_state TO catalog_sync_state");
        }
        publish(8, 4);
        scheduler.run();
        await().atMost(Duration.ofSeconds(20)).until(() -> receipts(id) == 1);
        expect(8, "Redis 8");
    }

    private void rebuildsWith(long version) {
        CENTRAL.respond(200, SnapshotFixtures.json(version));
        synchronization.synchronize();
        expect(version, "Snapshot " + version);
    }

    @Test
    void aVersionOlderThanTheWindowIsRebuilt() {
        publish(20, 15);
        rebuildsWith(20);
    }

    @Test
    void aMissingChangeIsRebuilt() {
        publish(10, 4);
        redis.delete(PREFIX + "changes:9");
        rebuildsWith(10);
    }

    @Test
    void aSnapshotOlderThanTheOnePublishedIsStaleUntilRedisIsReached() {
        publish(10, 4);
        redis.delete(PREFIX + "changes:8");
        CENTRAL.respond(200, SnapshotFixtures.json(9));
        synchronization.synchronize();
        assertThat(version()).isEqualTo(9);
        assertThat(status.get().state()).isEqualTo(CatalogAvailability.STALE);
        synchronization.synchronize();
        expect(10, "Redis 10");
    }

    @Test
    void aMissingEntityIsRebuilt() {
        publish(8, 4);
        redis.opsForHash().delete(PREFIX + "professionals", "101");
        rebuildsWith(8);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-json", "{}", "{\"id\":101,\"categoryId\":1}"})
    void anInvalidEntityIsRebuilt(String body) {
        publish(8, 4);
        redis.opsForHash().put(PREFIX + "professionals", "101", body);
        rebuildsWith(8);
    }

    @Test
    void aReferenceToAMissingRowIsRebuiltAndNothingIsHalfApplied() {
        var foreign = new CatalogData(8, List.of(), List.of(new Professional(
                102, 99, "Orphan", "Professional", true, SnapshotFixtures.TIME, SnapshotFixtures.TIME)), List.of());
        assertThatThrownBy(() -> repository.apply(foreign)).isInstanceOf(CatalogDiscontinuityException.class);
        assertThat(version()).isEqualTo(7);
        publish(8, 4);
        redis.opsForHash().put(PREFIX + "professionals", "101", SnapshotFixtures.professional(99, "Orphan"));
        rebuildsWith(8);
    }

    @Test
    void missingMetadataIsRebuilt() {
        redis.delete(PREFIX + "metadata");
        rebuildsWith(8);
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 500})
    void aRejectedSnapshotKeepsThePreviousCopy(int httpStatus) {
        redis.delete(PREFIX + "metadata");
        CENTRAL.respond(httpStatus, "{\"detail\":\"fictional-private-detail\"}");
        assertThatThrownBy(synchronization::synchronize).hasMessage("SNAPSHOT_HTTP_" + httpStatus);
        assertThat(version()).isEqualTo(7);
        assertThat(status.get().state()).isEqualTo(CatalogAvailability.FAILED);
        rebuildsWithANewSessionIfNeeded(httpStatus);
    }

    private void rebuildsWithANewSessionIfNeeded(int httpStatus) {
        if (httpStatus == 401) {
            CENTRAL.respond(200, TechnicalIntegrationTestServer.login(TechnicalIntegrationTestServer.TOKEN, "PROVISIONED"));
        }
        rebuildsWith(9);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-json", "{}", "{\"snapshotVersion\":8}", "INVALID_REFERENCE"})
    void anInvalidSnapshotKeepsThePreviousCopy(String body) {
        redis.delete(PREFIX + "metadata");
        CENTRAL.respond(200, body.equals("INVALID_REFERENCE")
                ? SnapshotFixtures.json(8).replace("\"categoryId\":1", "\"categoryId\":99") : body);
        assertThatThrownBy(synchronization::synchronize).isInstanceOf(SynchronizationException.class);
        assertThat(version()).isEqualTo(7);
        assertThat(name()).isEqualTo("Version 7");
        assertThat(status.get().state()).isEqualTo(CatalogAvailability.FAILED);
    }

    @Test
    void theSnapshotReplacesTheWholeCopyAndAnEmptyOneIsValid() {
        redis.delete(PREFIX + "metadata");
        CENTRAL.respond(200, SnapshotFixtures.emptyJson(8));
        synchronization.synchronize();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM professional", Integer.class)).isZero();
        assertThat(status.get().state()).isEqualTo(CatalogAvailability.CURRENT);
        assertThat(status.get().copyAvailable()).isTrue();
    }

    @Test
    void redisUnavailableIsInformedAndRecoversAlone() {
        long before = snapshotRequests();
        REDIS.getDockerClient().pauseContainerCmd(REDIS.getContainerId()).exec();
        try {
            assertThatThrownBy(synchronization::synchronize).hasMessage("REDIS_UNAVAILABLE");
            assertThat(status.get().state()).isEqualTo(CatalogAvailability.FAILED);
            assertThat(version()).isEqualTo(7);
        } finally {
            REDIS.getDockerClient().unpauseContainerCmd(REDIS.getContainerId()).exec();
        }
        publish(8, 4);
        scheduler.run();
        expect(8, "Redis 8");
        assertThat(snapshotRequests()).isEqualTo(before);
    }
}
