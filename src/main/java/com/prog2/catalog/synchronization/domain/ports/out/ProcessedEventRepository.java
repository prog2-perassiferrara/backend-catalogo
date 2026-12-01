package com.prog2.catalog.synchronization.domain.ports.out;

/** Avisos de Kafka ya procesados. */
public interface ProcessedEventRepository {
    boolean exists(String eventId);

    void add(String eventId, long newVersion);
}
