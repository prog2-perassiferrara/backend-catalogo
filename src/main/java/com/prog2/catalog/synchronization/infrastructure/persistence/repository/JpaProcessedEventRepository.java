package com.prog2.catalog.synchronization.infrastructure.persistence.repository;

import com.prog2.catalog.synchronization.infrastructure.persistence.entity.ProcessedEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JpaProcessedEventRepository extends JpaRepository<ProcessedEventEntity, String> {}
