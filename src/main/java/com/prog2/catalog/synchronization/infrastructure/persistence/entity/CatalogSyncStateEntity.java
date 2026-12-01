package com.prog2.catalog.synchronization.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Fila única con la versión local y el resultado de la última comprobación. */
@Entity
@Getter
@Setter
@Table(name = "catalog_sync_state")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CatalogSyncStateEntity {
    /** La tabla tiene una sola fila. */
    public static final long SINGLE_ROW = 1;

    @Id
    @Setter(AccessLevel.NONE)
    private Long id;

    @Column(name = "applied_version")
    private Long appliedVersion;

    @Column(name = "observed_version")
    private Long observedVersion;

    @Column(name = "last_checked_at")
    private Instant lastCheckedAt;

    @Column(name = "last_error")
    private String lastError;
}
