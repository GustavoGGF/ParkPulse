package com.parkpulse.integration.meshcentral;

import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncRun;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.integration.orchestration.SyncSourceEndpoint;
import com.parkpulse.service.MeshCentralConnectorConfigService;
import com.parkpulse.service.ReconciliationResult;
import com.parkpulse.service.ReconciliationService;
import com.parkpulse.service.SyncRunService;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.support.jsse.SSLContextParameters;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;

/**
 * Rota Apache Camel isolada para coleta de dispositivos via WebSocket ({@code camel-vertx-websocket})
 * no MeshCentral e publicação de {@code AssetSnapshot} em {@code direct:reconcile}.
 */
@Component
public class MeshCentralConnectorRoute extends RouteBuilder implements SyncSourceEndpoint {

    public static final String DIRECT_SYNC_MESHCENTRAL = "direct:sync-meshcentral";
    public static final String DIRECT_MESHCENTRAL_WS_FETCH = "direct:meshcentral-ws-fetch";

    public static final String ROUTE_ID_MESHCENTRAL_SYNC = "meshcentral-websocket-connector";
    public static final String ROUTE_ID_MESHCENTRAL_WS_FETCH = "meshcentral-ws-fetch";

    public static final String HEADER_MESH_AUTH = "x-meshauth";
    public static final String PROP_RUNTIME_SETTINGS = "meshCentralRuntimeSettings";
    public static final String PAYLOAD_LIST_NODES = "{\"action\":\"nodes\"}";
    private static final String PROP_SEEN_MACHINE_IDS = "ParkPulseMeshCentralSeenMachineIds";

    private final MeshCentralConnectorConfigService configService;
    private final MeshCentralResponseParser responseParser;
    private final MeshCentralSnapshotMapper snapshotMapper;
    private final ReconciliationService reconciliationService;
    private final SyncRunService syncRunService;

    public MeshCentralConnectorRoute(
            MeshCentralConnectorConfigService configService,
            MeshCentralResponseParser responseParser,
            MeshCentralSnapshotMapper snapshotMapper,
            ReconciliationService reconciliationService,
            SyncRunService syncRunService) {
        this.configService = configService;
        this.responseParser = responseParser;
        this.snapshotMapper = snapshotMapper;
        this.reconciliationService = reconciliationService;
        this.syncRunService = syncRunService;
    }

    /** Bean TLS padrão utilizado pelo {@code camel-vertx-websocket} para conexões {@code wss://}. */
    @Bean("meshCentralSslContextParameters")
    SSLContextParameters meshCentralSslContextParameters() {
        return new SSLContextParameters();
    }

    @Override
    public SourceType sourceType() {
        return SourceType.MESHCENTRAL;
    }

    @Override
    public String endpointUri() {
        return DIRECT_SYNC_MESHCENTRAL;
    }

    @Override
    public boolean enabled() {
        return configService.isEnabled();
    }

    /** Configura a rota principal do MeshCentral e a sub-rota WebSocket. */
    @Override
    public void configure() {
        from(DIRECT_SYNC_MESHCENTRAL)
                .routeId(ROUTE_ID_MESHCENTRAL_SYNC)
                .setHeader(SyncOrchestratorRoute.HEADER_SOURCE_TYPE, constant(SourceType.MESHCENTRAL))
                .process(exchange -> {
                    exchange.setProperty(PROP_SEEN_MACHINE_IDS, ConcurrentHashMap.newKeySet());
                    Optional<MeshCentralProperties> settings = configService.resolveRuntimeSettings();
                    exchange.setProperty(PROP_RUNTIME_SETTINGS, settings.orElse(null));
                    if (settings.isPresent()) {
                        SyncRun run = syncRunService.startRun(SourceType.MESHCENTRAL);
                        if (run != null && run.getId() != null) {
                            exchange.getIn().setHeader(SyncOrchestratorRoute.HEADER_SYNC_RUN_ID, run.getId());
                            exchange.setProperty(SyncOrchestratorRoute.HEADER_SYNC_RUN_ID, run.getId());
                        }
                        exchange.setProperty(SyncOrchestratorRoute.PROP_PROCESSED_COUNT, new AtomicInteger(0));
                    }
                })
                .filter(exchangeProperty(PROP_RUNTIME_SETTINGS).isNotNull())
                    .to(DIRECT_MESHCENTRAL_WS_FETCH)
                    .bean(responseParser, "parseNodes")
                    .split(body())
                        .bean(snapshotMapper, "toSnapshot")
                        .to(SyncOrchestratorRoute.DIRECT_RECONCILE)
                        .process(exchange -> {
                            AtomicInteger counter = exchange.getProperty(
                                    SyncOrchestratorRoute.PROP_PROCESSED_COUNT, AtomicInteger.class);
                            if (counter != null) {
                                counter.incrementAndGet();
                            }
                            Object body = exchange.getIn().getBody();
                            if (body instanceof ReconciliationResult result
                                    && result.machine() != null
                                    && result.machine().getId() != null) {
                                @SuppressWarnings("unchecked")
                                Set<Long> seen = exchange.getProperty(PROP_SEEN_MACHINE_IDS, Set.class);
                                if (seen != null) {
                                    seen.add(result.machine().getId());
                                }
                            }
                        })
                    .end()
                    .process(exchange -> {
                        @SuppressWarnings("unchecked")
                        Set<Long> seen = exchange.getProperty(PROP_SEEN_MACHINE_IDS, Set.class);
                        if (seen != null && !seen.isEmpty()) {
                            reconciliationService.pruneStaleSourceRecords(SourceType.MESHCENTRAL, seen);
                        }
                        Long runId = exchange.getProperty(SyncOrchestratorRoute.HEADER_SYNC_RUN_ID, Long.class);
                        if (runId != null) {
                            AtomicInteger counter = exchange.getProperty(
                                    SyncOrchestratorRoute.PROP_PROCESSED_COUNT, AtomicInteger.class);
                            int processed = counter != null ? counter.get() : 0;
                            syncRunService.finishRun(runId, processed, 0, null);
                        }
                    })
                .end();

        from(DIRECT_MESHCENTRAL_WS_FETCH)
                .routeId(ROUTE_ID_MESHCENTRAL_WS_FETCH)
                .process(exchange -> {
                    MeshCentralProperties settings = exchange.getProperty(
                            PROP_RUNTIME_SETTINGS, MeshCentralProperties.class);
                    if (settings != null) {
                        String authHeader = settings.buildMeshAuthHeader();
                        if (authHeader != null) {
                            exchange.getIn().setHeader(HEADER_MESH_AUTH, authHeader);
                        }
                        exchange.setProperty("meshCentralWsUri", settings.toCamelWebsocketUri());
                    }
                    exchange.getIn().setBody(PAYLOAD_LIST_NODES);
                })
                .toD("${exchangeProperty.meshCentralWsUri}");
    }
}
