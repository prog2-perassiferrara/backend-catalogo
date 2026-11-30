package com.prog2.catalog.synchronization.infrastructure.config;

import java.time.Clock;
import com.prog2.catalog.synchronization.application.service.CatalogSynchronizationGuard;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import org.springframework.context.annotation.Bean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.listener.CommonErrorHandler;
import com.prog2.catalog.synchronization.infrastructure.messaging.CatalogUpdatedListener;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

import com.prog2.catalog.infrastructure.config.IntegrationProperties;
import com.prog2.catalog.infrastructure.config.CatalogOperationalProperties;
import com.prog2.catalog.synchronization.application.usecases.SynchronizeCatalogUseCaseImpl;
import com.prog2.catalog.synchronization.application.usecases.RecoverCatalogUseCaseImpl;
import com.prog2.catalog.synchronization.application.usecases.UpdateCatalogUseCaseImpl;
import com.prog2.catalog.synchronization.domain.ports.in.RecoverCatalogUseCase;
import com.prog2.catalog.synchronization.domain.ports.in.UpdateCatalogUseCase;
import com.prog2.catalog.infrastructure.config.CatalogRemoteClients;
import com.prog2.catalog.infrastructure.startup.CatalogSynchronizationMonitor;
import com.prog2.catalog.synchronization.infrastructure.redis.adapter.RedisCatalogChangesAdapter;
import com.prog2.catalog.synchronization.domain.ports.in.SynchronizeCatalogUseCase;
import com.prog2.catalog.synchronization.domain.ports.out.*;
import com.prog2.catalog.synchronization.infrastructure.client.adapter.WebClientCatalogSnapshotAdapter;
import com.prog2.catalog.synchronization.infrastructure.client.mapper.CatalogSnapshotResponseMapper;

/** Composición del slice con límites operativos locales validados al arrancar. */
@Configuration(proxyBeanMethods = false)
public class SynchronizationConfiguration {
    @Bean
    CatalogRemoteClients catalogRemoteClients(KafkaListenerEndpointRegistry registry) {
        return new CatalogRemoteClients(registry);
    }

    @Bean
    CatalogUpdatedListener catalogUpdatedListener(UpdateCatalogUseCase updates, JsonMapper mapper, Clock clock, CatalogRemoteClients clients) {
        return new CatalogUpdatedListener(updates, mapper, clock, clients::stopConsumer);
    }

    @Bean
    CommonErrorHandler catalogKafkaErrorHandler(CatalogRemoteClients clients) {
        return clients.errorHandler();
    }

    @Bean(destroyMethod = "close")
    RedisCatalogChangesAdapter catalogChangesGateway(StringRedisTemplate redis, @Value("${CATALOG_REDIS_NAMESPACE}") String namespace, JsonMapper json,
            CatalogSnapshotResponseMapper entities, CatalogOperationalProperties operational) {
        return new RedisCatalogChangesAdapter(() -> redis, () -> namespace, json, entities,
                Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon(true).name("catalog-redis-reader").factory()),
                operational.redis().readTimeout(), 8 * 1024 * 1024);
    }

    @Bean
    RecoverCatalogUseCase recoverCatalogUseCase(SynchronizeCatalogUseCase snapshots, CatalogUpdateRepository repository,
            TechnicalAccessGateway access, Clock clock, CatalogSynchronizationGuard catalogSynchronizationLock,
            CatalogOperationalProperties operational) {
        return new RecoverCatalogUseCaseImpl(snapshots, repository, access, clock,
                operational.recovery(), catalogSynchronizationLock);
    }

    @Bean
    UpdateCatalogUseCase updateCatalogUseCase(CatalogChangesGateway changes, CatalogUpdateRepository repository,
            RecoverCatalogUseCase recovery, TechnicalAccessGateway access,
            Clock clock, CatalogSynchronizationGuard catalogSynchronizationLock, CatalogOperationalProperties operational) {
        return new UpdateCatalogUseCaseImpl(changes, repository, recovery, access, clock,
                operational.incremental(), catalogSynchronizationLock);
    }

    @Bean(destroyMethod = "close")
    CatalogSynchronizationMonitor catalogSynchronizationMonitor(CatalogRemoteClients clients,
            TechnicalAccessGateway access, CatalogSnapshotRepository snapshots, UpdateCatalogUseCase updates,
            ScheduledExecutorService catalogCheckScheduler, CatalogOperationalProperties operational) {
        return new CatalogSynchronizationMonitor(clients, access, snapshots, updates, catalogCheckScheduler,
                operational.monitorInterval());
    }

    /** Spring garantiza el cierre del recurso también si otro bean impide completar el arranque. */
    @Bean(destroyMethod = "shutdownNow")
    ScheduledExecutorService catalogCheckScheduler() {
        return Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().name("catalog-checks").factory());
    }
    @Bean
    CatalogSnapshotResponseMapper catalogSnapshotResponseMapper(JsonMapper mapper) {
        return new CatalogSnapshotResponseMapper(mapper);
    }

    @Bean
    CatalogSnapshotGateway catalogSnapshotGateway(IntegrationProperties properties, JsonMapper mapper,
            CatalogSnapshotResponseMapper snapshotMapper, CatalogOperationalProperties operational) {
        var settings = operational.snapshot();
        return new WebClientCatalogSnapshotAdapter(properties.baseUrl(), mapper, snapshotMapper,
                settings.connectTimeout(), settings.readTimeout(), settings.requestTimeout(), 8 * 1024 * 1024);
    }

    @Bean
    SynchronizeCatalogUseCase synchronizeCatalogUseCase(CatalogSnapshotGateway gateway,
            CatalogSnapshotRepository repository, TechnicalAccessGateway access, Clock clock,
            CatalogSynchronizationGuard catalogSynchronizationLock, CatalogOperationalProperties operational) {
        var settings = operational.snapshot();
        return new SynchronizeCatalogUseCaseImpl(gateway, repository, access, clock, settings.maxAttempts(), settings.retryDelay(),
                catalogSynchronizationLock);
    }
}
