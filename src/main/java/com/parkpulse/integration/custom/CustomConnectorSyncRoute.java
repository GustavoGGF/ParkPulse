package com.parkpulse.integration.custom;

import com.parkpulse.domain.CustomConnectorConfig;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.repository.CustomConnectorConfigRepository;
import com.parkpulse.service.ReconciliationResult;
import com.parkpulse.service.ReconciliationService;
import com.parkpulse.service.SyncRunService;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.camel.builder.RouteBuilder;
import org.springframework.stereotype.Component;

/** Rota Apache Camel responsável pelo disparo paralelo e execução isolada dos conectores customizados. */
@Component
public class CustomConnectorSyncRoute extends RouteBuilder {

    public static final String DIRECT_SYNC_CUSTOM_ALL = "direct:sync-custom-all";
    public static final String DIRECT_SYNC_CUSTOM = "direct:sync-custom";
    public static final String ROUTE_ID_DISPATCHER = "custom-connectors-dispatcher";
    public static final String ROUTE_ID_SYNC = "custom-connector-sync";

    private final CustomConnectorConfigRepository configRepository;
    private final CustomConnectorExecutionService executionService;
    private final ReconciliationService reconciliationService;
    private final SyncRunService syncRunService;

    public CustomConnectorSyncRoute(
            CustomConnectorConfigRepository configRepository,
            CustomConnectorExecutionService executionService,
            ReconciliationService reconciliationService,
            SyncRunService syncRunService) {
        this.configRepository = configRepository;
        this.executionService = executionService;
        this.reconciliationService = reconciliationService;
        this.syncRunService = syncRunService;
    }

    /** Configura as rotas de fan-out e sincronização individual de conectores customizados. */
    @Override
    public void configure() {
        from(DIRECT_SYNC_CUSTOM_ALL)
                .routeId(ROUTE_ID_DISPATCHER)
                .process(exchange -> {
                    List<String> keys = configRepository.findByEnabledTrueOrderByDisplayNameAsc().stream()
                            .map(CustomConnectorConfig::getSourceKey)
                            .toList();
                    exchange.getIn().setBody(keys);
                })
                .split(body()).parallelProcessing()
                    .setHeader(SyncOrchestratorRoute.HEADER_SOURCE_TYPE, body())
                    .to(DIRECT_SYNC_CUSTOM)
                .end();

        from(DIRECT_SYNC_CUSTOM)
                .routeId(ROUTE_ID_SYNC)
                .process(exchange -> {
                    String sourceKey = exchange.getIn().getHeader(SyncOrchestratorRoute.HEADER_SOURCE_TYPE, String.class);
                    if (sourceKey == null || sourceKey.isBlank()) {
                        sourceKey = exchange.getIn().getBody(String.class);
                    }
                    if (sourceKey == null || sourceKey.isBlank()) {
                        return;
                    }
                    exchange.getIn().setHeader(SyncOrchestratorRoute.HEADER_SOURCE_TYPE, sourceKey);
                    Map<?, Long> preCreated = exchange.getIn().getHeader(
                            SyncOrchestratorRoute.HEADER_PRECREATED_RUN_IDS, Map.class);
                    Long runId = syncRunService.resolveOrStartRunId(sourceKey, preCreated);
                    exchange.getIn().setHeader(SyncOrchestratorRoute.HEADER_SYNC_RUN_ID, runId);
                    AtomicInteger processed = new AtomicInteger(0);
                    exchange.setProperty(SyncOrchestratorRoute.PROP_PROCESSED_COUNT, processed);

                    CustomConnectorExecutionService.ExecutionResult result =
                            executionService.executeBySourceKey(sourceKey);
                    Set<Long> seenMachineIds = new LinkedHashSet<>();
                    int errors = 0;
                    StringBuilder errorMessages = new StringBuilder();

                    for (AssetSnapshot snapshot : result.snapshots()) {
                        try {
                            ReconciliationResult rec = reconciliationService.reconcileWithPolicy(
                                    snapshot, result.definition().reconciliationPolicy());
                            processed.incrementAndGet();
                            if (rec.machine() != null && rec.machine().getId() != null) {
                                seenMachineIds.add(rec.machine().getId());
                            }
                        } catch (RuntimeException ex) {
                            errors++;
                            if (errorMessages.length() > 0) {
                                errorMessages.append("; ");
                            }
                            errorMessages.append(ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName());
                        }
                    }

                    if (errors == 0 && result.definition().pruneStaleRecords()) {
                        reconciliationService.pruneStaleSourceRecords(sourceKey, seenMachineIds);
                    }
                    if (runId != null) {
                        syncRunService.finishRun(
                                runId,
                                processed.get(),
                                errors,
                                errorMessages.length() == 0 ? null : errorMessages.toString());
                    }
                });
    }
}
