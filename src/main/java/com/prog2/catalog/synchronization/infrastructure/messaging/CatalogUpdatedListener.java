package com.prog2.catalog.synchronization.infrastructure.messaging;

import com.prog2.catalog.synchronization.domain.ports.in.HandleCatalogUpdatedUseCase;
import com.prog2.catalog.synchronization.infrastructure.messaging.dto.CatalogUpdatedResponse;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Escucha los avisos de versión nueva. El offset se confirma después de que el caso de uso terminó. Un
 * mensaje que no cumple el contrato se descarta: repetirlo no lo arregla.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CatalogUpdatedListener {
    public static final String ID = "catalog-updates";
    private final JsonMapper json;
    private final HandleCatalogUpdatedUseCase updates;

    @KafkaListener(id = ID, idIsGroup = false, topics = "${CATALOG_KAFKA_TOPIC}")
    public void onMessage(ConsumerRecord<String, String> message) {
        parse(message.value()).filter(CatalogUpdatedResponse::isValid)
                .ifPresentOrElse(
                event -> updates.handle(event.eventId(), event.newVersion()),
                () -> log.warn("Invalid catalog event discarded, offset {}", message.offset()));
    }

    private Optional<CatalogUpdatedResponse> parse(String body) {
        try {
            return body == null ? Optional.empty()
                    : Optional.ofNullable(json.readValue(body, CatalogUpdatedResponse.class));
        } catch (JacksonException _) {
            return Optional.empty();
        }
    }
}
