package com.prog2.catalog.synchronization;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.prog2.catalog.synchronization.domain.enums.SynchronizationPhase;
import com.prog2.catalog.synchronization.domain.model.CatalogUpdateResult;
import com.prog2.catalog.synchronization.domain.ports.in.UpdateCatalogUseCase;
import com.prog2.catalog.synchronization.infrastructure.messaging.CatalogUpdatedListener;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import tools.jackson.databind.json.JsonMapper;

@SpringJUnitConfig(CatalogKafkaListenerTests.Config.class)
@TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
@EmbeddedKafka(topics = CatalogKafkaListenerTests.TOPIC, partitions = 1,
        bootstrapServersProperty = "test.catalog.kafka.bootstrap-servers")
@TestPropertySource(properties = {
        "spring.kafka.bootstrap-servers=${test.catalog.kafka.bootstrap-servers}",
        "spring.kafka.consumer.group-id=catalog-test-group",
        "spring.kafka.consumer.auto-offset-reset=earliest",
        "spring.kafka.consumer.enable-auto-commit=false",
        "spring.kafka.listener.ack-mode=manual_immediate",
        "CATALOG_KAFKA_TOPIC=catalog-updates-test"
})
class CatalogKafkaListenerTests {
    static final String TOPIC = "catalog-updates-test";
    private static final String GROUP = "catalog-test-group";
    private final KafkaListenerEndpointRegistry registry;
    private final UpdateCatalogUseCase updates;
    private final String servers;

    CatalogKafkaListenerTests(KafkaListenerEndpointRegistry registry, UpdateCatalogUseCase updates,
            @Value("${spring.kafka.bootstrap-servers}") String servers) {
        this.registry = registry;
        this.updates = updates;
        this.servers = servers;
    }

    @Test
    void startsOnDemandAndCommitsRecognizedNotification() throws Exception {
        when(updates.process(any())).thenReturn(new CatalogUpdateResult(
                SynchronizationPhase.IN_PROGRESS, true, null, null, null));
        var container = registry.getListenerContainer(CatalogUpdatedListener.ID);
        assertNotNull(container);
        assertFalse(container.isRunning());
        container.start();

        var configuration = Map.<String, Object>of("bootstrap.servers", servers);
        var partition = new TopicPartition(TOPIC, 0);
        try (var producer = new KafkaProducer<>(configuration, new StringSerializer(), new StringSerializer());
                var admin = Admin.create(configuration)) {
            producer.send(new ProducerRecord<>(TOPIC, "2", """
                    {"eventType":"CatalogUpdated","schemaVersion":1,"eventId":"evt-1",
                     "newVersion":2,"occurredAt":"2026-01-01T00:00:00Z","source":"test"}
                    """)).get(10, TimeUnit.SECONDS);
            boolean acknowledged = false;
            long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
            while (!acknowledged && System.nanoTime() < deadline) {
                var offsets = admin.listConsumerGroupOffsets(GROUP).partitionsToOffsetAndMetadata()
                        .get(5, TimeUnit.SECONDS);
                acknowledged = offsets.containsKey(partition) && offsets.get(partition).offset() == 1;
                if (!acknowledged) Thread.sleep(50);
            }
            assertTrue(acknowledged, "El consumidor debe confirmar el evento reconocido");
            verify(updates).process(any());
        }
    }

    @Configuration
    @ImportAutoConfiguration(KafkaAutoConfiguration.class)
    static class Config {
        @Bean
        UpdateCatalogUseCase updates() {
            return mock(UpdateCatalogUseCase.class);
        }

        @Bean
        CatalogUpdatedListener listener(UpdateCatalogUseCase updates) {
            return new CatalogUpdatedListener(updates, JsonMapper.builder().build(), Clock.systemUTC(), () -> {});
        }
    }
}
