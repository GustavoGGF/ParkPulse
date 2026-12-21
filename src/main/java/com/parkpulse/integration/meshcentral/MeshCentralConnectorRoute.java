package com.parkpulse.integration.meshcentral;

import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.integration.orchestration.SyncSourceEndpoint;
import com.parkpulse.service.MeshCentralConnectorConfigService;
import com.parkpulse.service.ReconciliationResult;
import com.parkpulse.service.ReconciliationService;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.camel.builder.RouteBuilder;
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

    public MeshCentralConnectorRoute(
            MeshCentralConnectorConfigService configService,
            MeshCentralResponseParser responseParser,
            MeshCentralSnapshotMapper snapshotMapper,
            ReconciliationService reconciliationService) {
        this.configService = configService;
        this.responseParser = responseParser;
        this.snapshotMapper = snapshotMapper;
        this.reconciliationService = reconciliationService;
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
                })
                .filter(exchangeProperty(PROP_RUNTIME_SETTINGS).isNotNull())
                    .to(DIRECT_MESHCENTRAL_WS_FETCH)
                    .bean(responseParser, "parseNodes")
                    .split(body())
                        .bean(snapshotMapper, "toSnapshot")
                        .to(SyncOrchestratorRoute.DIRECT_RECONCILE)
                        .process(exchange -> {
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
