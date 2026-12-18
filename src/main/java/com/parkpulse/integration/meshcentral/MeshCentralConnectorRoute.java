package com.parkpulse.integration.meshcentral;

import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.integration.orchestration.SyncSourceEndpoint;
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
    public static final String PAYLOAD_LIST_NODES = "{\"action\":\"nodes\"}";

    private final MeshCentralProperties properties;
    private final MeshCentralResponseParser responseParser;
    private final MeshCentralSnapshotMapper snapshotMapper;

    public MeshCentralConnectorRoute(
            MeshCentralProperties properties,
            MeshCentralResponseParser responseParser,
            MeshCentralSnapshotMapper snapshotMapper) {
        this.properties = properties;
        this.responseParser = responseParser;
        this.snapshotMapper = snapshotMapper;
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
        return properties.enabled() && properties.isConfigured();
    }

    /** Configura a rota principal do MeshCentral e a sub-rota WebSocket. */
    @Override
    public void configure() {
        from(DIRECT_SYNC_MESHCENTRAL)
                .routeId(ROUTE_ID_MESHCENTRAL_SYNC)
                .setHeader(SyncOrchestratorRoute.HEADER_SOURCE_TYPE, constant(SourceType.MESHCENTRAL))
                .filter(exchange -> enabled())
                    .to(DIRECT_MESHCENTRAL_WS_FETCH)
                    .bean(responseParser, "parseNodes")
                    .split(body())
                        .bean(snapshotMapper, "toSnapshot")
                        .to(SyncOrchestratorRoute.DIRECT_RECONCILE)
                    .end()
                .end();

        from(DIRECT_MESHCENTRAL_WS_FETCH)
                .routeId(ROUTE_ID_MESHCENTRAL_WS_FETCH)
                .process(exchange -> {
                    String authHeader = properties.buildMeshAuthHeader();
                    if (authHeader != null) {
                        exchange.getIn().setHeader(HEADER_MESH_AUTH, authHeader);
                    }
                    exchange.getIn().setBody(PAYLOAD_LIST_NODES);
                })
                .toD(properties.toCamelWebsocketUri() != null
                        ? properties.toCamelWebsocketUri()
                        : "vertx-websocket:localhost/control.ashx");
    }
}
