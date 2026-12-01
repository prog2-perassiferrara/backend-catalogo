package com.prog2.catalog.synchronization.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "processed_event")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ProcessedEventEntity {
    @Id
    @Column(name = "event_id")
    private String eventId;

    @Column(name = "new_version")
    private long newVersion;

    @Column(name = "processed_at")
    private Instant processedAt;
}
