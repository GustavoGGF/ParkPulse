package com.parkpulse.integration.orchestration;

import com.parkpulse.integration.config.SyncOrchestrationProperties;
import com.parkpulse.observability.ParkPulseBusinessMetrics;
import com.parkpulse.service.ReconciliationService;
import java.time.Duration;
import org.apache.camel.CamelContext;
import org.apache.camel.builder.DeadLetterChannelBuilder;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.spring.boot.CamelContextConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;

/**
 * Rota orquestradora Apache Camel responsável pelo disparo paralelo das fontes,
 * encaminhamento para reconciliação ({@code direct:reconcile}) e isolamento de falhas via Dead Letter Channel.
 */
@Component
public class SyncOrchestratorRoute extends RouteBuilder {

    private static final Logger log = LoggerFactory.getLogger(SyncOrchestratorRoute.class);

    public static final String DIRECT_SYNC_ALL = "direct:sync-all";
    public static final String DIRECT_SYNC_PRIMARY = "direct:sync-primary";
    public static final String DIRECT_SYNC_SECONDARY = "direct:sync-secondary";
    public static final String DIRECT_SYNC_CLEANUP = "direct:sync-cleanup";
    public static final String DIRECT_RECONCILE = "direct:reconcile";
    public static final String DIRECT_SYNC_DLQ = "direct:sync-dlq";
    public static final String HEADER_SOURCE_TYPE = "ParkPulseSourceType";
    public static final String HEADER_SYNC_RUN_ID = "ParkPulseSyncRunId";
    public static final String HEADER_PRECREATED_RUN_IDS = "ParkPulsePrecreatedSyncRunIds";
    public static final String PROP_PROCESSED_COUNT = "ParkPulseSyncProcessedCount";
    public static final String PROP_SYNC_LOCK_ACQUIRED = "ParkPulseSyncLockAcquired";
    public static final String PROP_SYNC_START_NANOS = "ParkPulseSyncStartNanos";

    public static final String ROUTE_ID_TIMER = "sync-timer-trigger";
    public static final String ROUTE_ID_ORCHESTRATOR = "sync-orchestrator";
    public static final String ROUTE_ID_SYNC_PRIMARY = "sync-primary-stage";
    public static final String ROUTE_ID_SYNC_SECONDARY = "sync-secondary-stage";
    public static final String ROUTE_ID_SYNC_CLEANUP = "sync-cleanup-stage";
    public static final String ROUTE_ID_RECONCILE = "asset-reconcile";
    public static final String ROUTE_ID_DLQ = "sync-dead-letter-channel";

    private final SyncOrchestrationProperties properties;
    private final SyncSourceRegistry syncSourceRegistry;
    private final ReconciliationService reconciliationService;
    private final SyncDeadLetterProcessor syncDeadLetterProcessor;
    private final SyncExecutionGuard syncExecutionGuard;
    private final ParkPulseBusinessMetrics businessMetrics;

    public SyncOrchestratorRoute(
            SyncOrchestrationProperties properties,
            SyncSourceRegistry syncSourceRegistry,
            ReconciliationService reconciliationService,
            SyncDeadLetterProcessor syncDeadLetterProcessor,
            SyncExecutionGuard syncExecutionGuard) {
        this(properties, syncSourceRegistry, reconciliationService, syncDeadLetterProcessor, syncExecutionGuard, null);
    }

    @Autowired
    public SyncOrchestratorRoute(
            SyncOrchestrationProperties properties,
            SyncSourceRegistry syncSourceRegistry,
            ReconciliationService reconciliationService,
            SyncDeadLetterProcessor syncDeadLetterProcessor,
            SyncExecutionGuard syncExecutionGuard,
            ParkPulseBusinessMetrics businessMetrics) {
        this.properties = properties;
        this.syncSourceRegistry = syncSourceRegistry;
        this.reconciliationService = reconciliationService;
        this.syncDeadLetterProcessor = syncDeadLetterProcessor;
        this.syncExecutionGuard = syncExecutionGuard;
        this.businessMetrics = businessMetrics;
    }

    /** Registra o Dead Letter Channel como manipulador de erros padrão do CamelContext. */
    @Bean
    CamelContextConfiguration syncCamelContextConfiguration() {
        return new CamelContextConfiguration() {
            @Override
            public void beforeApplicationStart(CamelContext camelContext) {
                camelContext.getCamelContextExtension().setErrorHandlerFactory(syncDeadLetterErrorHandler());
            }

            @Override
            public void afterApplicationStart(CamelContext camelContext) {
                // Sem ação necessária após inicialização
            }
        };
    }

    private DeadLetterChannelBuilder syncDeadLetterErrorHandler() {
        SyncOrchestrationProperties.Retry retry = properties.retry();
        DeadLetterChannelBuilder builder = new DeadLetterChannelBuilder(DIRECT_SYNC_DLQ);
        builder.maximumRedeliveries(retry.maximumRedeliveries());
        builder.redeliveryDelay(retry.redeliveryDelayMs());
        builder.useExponentialBackOff();
        builder.backOffMultiplier(retry.backOffMultiplier());
        builder.maximumRedeliveryDelay(retry.maximumRedeliveryDelayMs());
        builder.logRetryAttempted(true);
        return builder;
    }

    /** Configura as rotas de orquestração, reconciliação e Dead Letter Channel. */
    @Override
    public void configure() {
        errorHandler(syncDeadLetterErrorHandler());

        if (properties.schedule().enabled()) {
            fromF("timer:parkpulse-sync?period=%d&delay=%d",
                    properties.schedule().periodMs(), properties.schedule().delayMs())
                    .routeId(ROUTE_ID_TIMER)
                    .to(DIRECT_SYNC_ALL);
        }

        from(DIRECT_SYNC_ALL)
                .routeId(ROUTE_ID_ORCHESTRATOR)
                .onCompletion()
                    .onWhen(exchangeProperty(PROP_SYNC_LOCK_ACQUIRED).isEqualTo(true))
                    .process(exchange -> {
                        syncExecutionGuard.release();
                        Long startNanos = exchange.getProperty(PROP_SYNC_START_NANOS, Long.class);
                        if (businessMetrics != null && startNanos != null) {
                            businessMetrics.recordSyncAllDuration(Duration.ofNanos(System.nanoTime() - startNanos));
                        }
                    })
                .end()
                .process(exchange -> {
                    boolean acquired = syncExecutionGuard.tryAcquire();
                    exchange.setProperty(PROP_SYNC_LOCK_ACQUIRED, acquired);
                    if (acquired) {
                        exchange.setProperty(PROP_SYNC_START_NANOS, System.nanoTime());
                    } else {
                        log.info("Skipping direct:sync-all trigger because a synchronization is already in progress.");
                    }
                })
                .filter(exchangeProperty(PROP_SYNC_LOCK_ACQUIRED).isEqualTo(true))
                    .multicast()
                    .to(DIRECT_SYNC_PRIMARY, DIRECT_SYNC_SECONDARY, DIRECT_SYNC_CLEANUP)
                .end();

        from(DIRECT_SYNC_PRIMARY)
                .routeId(ROUTE_ID_SYNC_PRIMARY)
                .recipientList(method(syncSourceRegistry, "resolvePrimaryEndpoints"));

        from(DIRECT_SYNC_SECONDARY)
                .routeId(ROUTE_ID_SYNC_SECONDARY)
                .recipientList(method(syncSourceRegistry, "resolveSecondaryEndpoints"))
                .parallelProcessing();

        from(DIRECT_SYNC_CLEANUP)
                .routeId(ROUTE_ID_SYNC_CLEANUP)
                .bean(reconciliationService, "cleanupOrphanMachines");

        from(DIRECT_RECONCILE)
                .routeId(ROUTE_ID_RECONCILE)
                .bean(reconciliationService, "reconcile");

        from(DIRECT_SYNC_DLQ)
                .routeId(ROUTE_ID_DLQ)
                .errorHandler(noErrorHandler())
                .process(syncDeadLetterProcessor);
    }
}
