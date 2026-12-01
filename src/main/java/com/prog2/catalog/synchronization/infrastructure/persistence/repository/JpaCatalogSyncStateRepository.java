package com.prog2.catalog.synchronization.infrastructure.persistence.repository;

import com.prog2.catalog.synchronization.infrastructure.persistence.entity.CatalogSyncStateEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaCatalogSyncStateRepository extends JpaRepository<CatalogSyncStateEntity, Long> {}
