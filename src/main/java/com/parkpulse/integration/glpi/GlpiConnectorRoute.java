package com.parkpulse.integration.glpi;

import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncRun;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.integration.orchestration.SyncSourceEndpoint;
import com.parkpulse.service.GlpiConnectorConfigService;
import com.parkpulse.service.ReconciliationResult;
import com.parkpulse.service.ReconciliationService;
import com.parkpulse.service.SyncRunService;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.camel.Exchange;
import org.apache.camel.builder.RouteBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Rota Apache Camel isolada para coleta de computadores da REST API ({@code apirest.php}) do GLPI
 * com gestão de sessão ({@code initSession}/{@code killSession}), paginação e publicação em {@code direct:reconcile}.
 */
@Component
public class GlpiConnectorRoute extends RouteBuilder implements SyncSourceEndpoint {

    private static final Logger log = LoggerFactory.getLogger(GlpiConnectorRoute.class);

    public static final String DIRECT_SYNC_GLPI = "direct:sync-glpi";
    public static final String DIRECT_GLPI_INIT_SESSION = "direct:glpi-init-session";
    public static final String DIRECT_GLPI_PAGINATE = "direct:glpi-paginate";
    public static final String DIRECT_GLPI_FETCH_COMPUTERS = "direct:glpi-fetch-computers-page";
    public static final String DIRECT_GLPI_KILL_SESSION = "direct:glpi-kill-session";
    public static final String DIRECT_GLPI_V2_TOKEN = "direct:glpi-v2-token";
    public static final String DIRECT_GLPI_V2_PAGINATE = "direct:glpi-v2-paginate";
    public static final String DIRECT_GLPI_V2_FETCH_COMPUTERS = "direct:glpi-v2-fetch-computers-page";

    public static final String ROUTE_ID_GLPI_SYNC = "glpi-rest-connector";
    public static final String ROUTE_ID_GLPI_INIT = "glpi-init-session";
    public static final String ROUTE_ID_GLPI_PAGINATE = "glpi-paginate";
    public static final String ROUTE_ID_GLPI_FETCH = "glpi-fetch-computers-page";
    public static final String ROUTE_ID_GLPI_KILL = "glpi-kill-session";
    public static final String ROUTE_ID_GLPI_V2_TOKEN = "glpi-v2-oauth-token";
    public static final String ROUTE_ID_GLPI_V2_PAGINATE = "glpi-v2-paginate";
    public static final String ROUTE_ID_GLPI_V2_FETCH = "glpi-v2-fetch-computers-page";

    public static final String PROP_SESSION_TOKEN = "glpiSessionToken";
    public static final String PROP_ACCESS_TOKEN = "glpiAccessToken";
    public static final String PROP_RANGE = "glpiRange";
    public static final String PROP_OFFSET = "glpiOffset";
    public static final String PROP_HAS_MORE = "glpiHasMore";
    private static final String PROP_SEEN_MACHINE_IDS = "ParkPulseGlpiSeenMachineIds";

    private final GlpiConnectorConfigService configService;
    private final GlpiResponseParser responseParser;
    private final GlpiSnapshotMapper snapshotMapper;
    private final ReconciliationService reconciliationService;
    private final SyncRunService syncRunService;

    public GlpiConnectorRoute(
            GlpiConnectorConfigService configService,
            GlpiResponseParser responseParser,
            GlpiSnapshotMapper snapshotMapper,
            ReconciliationService reconciliationService,
            SyncRunService syncRunService) {
        this.configService = configService;
        this.responseParser = responseParser;
        this.snapshotMapper = snapshotMapper;
        this.reconciliationService = reconciliationService;
        this.syncRunService = syncRunService;
    }

    @Override
    public SourceType sourceType() {
        return SourceType.GLPI;
    }

    @Override
    public String endpointUri() {
        return DIRECT_SYNC_GLPI;
    }

    @Override
    public boolean enabled() {
        return configService.isEnabled();
    }

    /** Configura a rota principal do GLPI e as sub-rotas HTTP de sessão e paginação. */
    @Override
    public void configure() {
        configureMainRoute();
        configureHttpSubRoutes();
    }

    private void configureMainRoute() {
        from(DIRECT_SYNC_GLPI)
                .routeId(ROUTE_ID_GLPI_SYNC)
                .onCompletion()
                    .onWhen(exchangeProperty(PROP_SESSION_TOKEN).isNotNull())
                    .to(DIRECT_GLPI_KILL_SESSION)
                .end()
                .setHeader(SyncOrchestratorRoute.HEADER_SOURCE_TYPE, constant(SourceType.GLPI))
                .process(exchange -> {
                    exchange.setProperty(PROP_SEEN_MACHINE_IDS, ConcurrentHashMap.newKeySet());
                    @SuppressWarnings("unchecked")
                    java.util.Map<SourceType, Long> preCreatedRunIds = exchange.getIn()
                            .getHeader(SyncOrchestratorRoute.HEADER_PRECREATED_RUN_IDS, java.util.Map.class);
                    Optional<GlpiProperties> settings = configService.resolveRuntimeSettings();
                    exchange.setProperty("glpiRuntimeSettings", settings.orElse(null));
                    if (settings.isPresent()) {
                        Long runId = syncRunService.resolveOrStartRunId(SourceType.GLPI, preCreatedRunIds);
                        if (runId != null) {
                            exchange.getIn().setHeader(SyncOrchestratorRoute.HEADER_SYNC_RUN_ID, runId);
                            exchange.setProperty(SyncOrchestratorRoute.HEADER_SYNC_RUN_ID, runId);
                        }
                        exchange.setProperty(SyncOrchestratorRoute.PROP_PROCESSED_COUNT, new AtomicInteger(0));
                    } else {
                        Long preCreatedId = preCreatedRunIds != null ? preCreatedRunIds.get(SourceType.GLPI) : null;
                        if (preCreatedId != null) {
                            syncRunService.finishRun(preCreatedId, 0, 0, null);
                        }
                    }
                })
                .filter(exchangeProperty("glpiRuntimeSettings").isNotNull())
                    .choice()
                        .when(exchange -> exchange.getProperty("glpiRuntimeSettings", GlpiProperties.class)
                                .apiVersion() == GlpiApiVersion.V2)
                            .to(DIRECT_GLPI_V2_TOKEN)
                            .process(exchange -> {
                                String body = exchange.getIn().getBody(String.class);
                                String accessToken = responseParser.extractAccessToken(body);
                                exchange.setProperty(PROP_ACCESS_TOKEN, accessToken);
                                exchange.setProperty(PROP_OFFSET, 0);
                                exchange.setProperty(PROP_HAS_MORE, true);
                            })
                            .to(DIRECT_GLPI_V2_PAGINATE)
                        .otherwise()
                            .to(DIRECT_GLPI_INIT_SESSION)
                            .process(exchange -> {
                                String body = exchange.getIn().getBody(String.class);
                                String sessionToken = responseParser.extractSessionToken(body);
                                exchange.setProperty(PROP_SESSION_TOKEN, sessionToken);
                                exchange.setProperty(PROP_OFFSET, 0);
                                exchange.setProperty(PROP_HAS_MORE, true);
                            })
                            .to(DIRECT_GLPI_PAGINATE)
                    .end()
                    .process(this::pruneStaleGlpiRecords)
                    .process(exchange -> {
                        Long runId = exchange.getProperty(SyncOrchestratorRoute.HEADER_SYNC_RUN_ID, Long.class);
                        if (runId != null) {
                            AtomicInteger counter = exchange.getProperty(
                                    SyncOrchestratorRoute.PROP_PROCESSED_COUNT, AtomicInteger.class);
                            int processed = counter != null ? counter.get() : 0;
                            syncRunService.finishRun(runId, processed, 0, null);
                        }
                    })
                .end();

        from(DIRECT_GLPI_PAGINATE)
                .routeId(ROUTE_ID_GLPI_PAGINATE)
                .loopDoWhile(exchangeProperty(PROP_HAS_MORE))
                    .process(exchange -> {
                        GlpiProperties settings = exchange.getProperty("glpiRuntimeSettings", GlpiProperties.class);
                        int offset = exchange.getProperty(PROP_OFFSET, Integer.class);
                        int end = offset + settings.pageSize() - 1;
                        exchange.setProperty(PROP_RANGE, offset + "-" + end);
                    })
                    .to(DIRECT_GLPI_FETCH_COMPUTERS)
                    .process(this::parseAndAdvanceOffset)
                    .split(body())
                        .bean(snapshotMapper, "toSnapshot")
                        .to(SyncOrchestratorRoute.DIRECT_RECONCILE)
                        .process(this::recordSeenMachineId)
                    .end()
                .end();

        from(DIRECT_GLPI_V2_PAGINATE)
                .routeId(ROUTE_ID_GLPI_V2_PAGINATE)
                .loopDoWhile(exchangeProperty(PROP_HAS_MORE))
                    .to(DIRECT_GLPI_V2_FETCH_COMPUTERS)
                    .process(this::parseAndAdvanceOffset)
                    .split(body())
                        .bean(snapshotMapper, "toSnapshot")
                        .to(SyncOrchestratorRoute.DIRECT_RECONCILE)
                        .process(this::recordSeenMachineId)
                    .end()
                .end();
    }

    private void recordSeenMachineId(Exchange exchange) {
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
    }

    private void pruneStaleGlpiRecords(Exchange exchange) {
        @SuppressWarnings("unchecked")
        Set<Long> seen = exchange.getProperty(PROP_SEEN_MACHINE_IDS, Set.class);
        if (seen != null && !seen.isEmpty()) {
            reconciliationService.pruneStaleSourceRecords(SourceType.GLPI, seen);
        }
    }

    private void parseAndAdvanceOffset(Exchange exchange) {
        GlpiProperties settings = exchange.getProperty("glpiRuntimeSettings", GlpiProperties.class);
        String body = exchange.getIn().getBody(String.class);
        List<GlpiComputerEntry> entries = responseParser.parseComputers(body);
        int offset = exchange.getProperty(PROP_OFFSET, Integer.class);
        exchange.setProperty(PROP_HAS_MORE, entries.size() >= settings.pageSize());
        exchange.setProperty(PROP_OFFSET, offset + settings.pageSize());
        exchange.getIn().setBody(entries);
    }

    private void configureHttpSubRoutes() {
        from(DIRECT_GLPI_INIT_SESSION)
                .routeId(ROUTE_ID_GLPI_INIT)
                .setHeader(Exchange.HTTP_METHOD, constant("GET"))
                .process(exchange -> {
                    GlpiProperties settings = exchange.getProperty("glpiRuntimeSettings", GlpiProperties.class);
                    exchange.getIn().setHeader("App-Token", settings.appToken());
                    exchange.getIn().setHeader("Authorization", "user_token " + settings.userToken());
                    exchange.setProperty("glpiInitUrl", settings.baseUrl() + "/initSession?bridgeEndpoint=true"
                            + "&connectTimeout=" + settings.connectTimeoutMs()
                            + "&soTimeout=" + settings.readTimeoutMs());
                })
                .toD("${exchangeProperty.glpiInitUrl}");

        from(DIRECT_GLPI_FETCH_COMPUTERS)
                .routeId(ROUTE_ID_GLPI_FETCH)
                .setHeader(Exchange.HTTP_METHOD, constant("GET"))
                .process(exchange -> {
                    GlpiProperties settings = exchange.getProperty("glpiRuntimeSettings", GlpiProperties.class);
                    String range = exchange.getProperty(PROP_RANGE, String.class);
                    exchange.getIn().setHeader("App-Token", settings.appToken());
                    exchange.getIn().setHeader("Session-Token", exchange.getProperty(PROP_SESSION_TOKEN));
                    exchange.setProperty("glpiFetchUrl", settings.baseUrl() + "/Computer?range=" + range
                            + "&bridgeEndpoint=true"
                            + "&connectTimeout=" + settings.connectTimeoutMs()
                            + "&soTimeout=" + settings.readTimeoutMs());
                })
                .toD("${exchangeProperty.glpiFetchUrl}");

        from(DIRECT_GLPI_KILL_SESSION)
                .routeId(ROUTE_ID_GLPI_KILL)
                .setHeader(Exchange.HTTP_METHOD, constant("GET"))
                .process(exchange -> {
                    GlpiProperties settings = exchange.getProperty("glpiRuntimeSettings", GlpiProperties.class);
                    exchange.getIn().setHeader("App-Token", settings.appToken());
                    exchange.getIn().setHeader("Session-Token", exchange.getProperty(PROP_SESSION_TOKEN));
                    exchange.setProperty("glpiKillUrl", settings.baseUrl() + "/killSession?bridgeEndpoint=true"
                            + "&connectTimeout=" + settings.connectTimeoutMs()
                            + "&soTimeout=" + settings.readTimeoutMs());
                })
                .toD("${exchangeProperty.glpiKillUrl}");

        from(DIRECT_GLPI_V2_TOKEN)
                .routeId(ROUTE_ID_GLPI_V2_TOKEN)
                .setHeader(Exchange.HTTP_METHOD, constant("POST"))
                .setHeader(Exchange.CONTENT_TYPE, constant("application/json"))
                .process(exchange -> {
                    GlpiProperties settings = exchange.getProperty("glpiRuntimeSettings", GlpiProperties.class);
                    exchange.getIn().setBody(buildOAuthTokenPayload(settings));
                    exchange.setProperty("glpiV2TokenUrl", settings.resolveV2TokenUrl()
                            + "?bridgeEndpoint=true"
                            + "&connectTimeout=" + settings.connectTimeoutMs()
                            + "&soTimeout=" + settings.readTimeoutMs());
                })
                .toD("${exchangeProperty.glpiV2TokenUrl}");

        from(DIRECT_GLPI_V2_FETCH_COMPUTERS)
                .routeId(ROUTE_ID_GLPI_V2_FETCH)
                .setHeader(Exchange.HTTP_METHOD, constant("GET"))
                .process(exchange -> {
                    GlpiProperties settings = exchange.getProperty("glpiRuntimeSettings", GlpiProperties.class);
                    int offset = exchange.getProperty(PROP_OFFSET, Integer.class);
                    String accessToken = exchange.getProperty(PROP_ACCESS_TOKEN, String.class);
                    exchange.getIn().setHeader("Authorization", "Bearer " + accessToken);
                    exchange.setProperty("glpiV2FetchUrl", settings.resolveV2ComputersUrl()
                            + "?start=" + offset
                            + "&limit=" + settings.pageSize()
                            + "&bridgeEndpoint=true"
                            + "&connectTimeout=" + settings.connectTimeoutMs()
                            + "&soTimeout=" + settings.readTimeoutMs());
                })
                .toD("${exchangeProperty.glpiV2FetchUrl}");
    }

    private static String buildOAuthTokenPayload(GlpiProperties settings) {
        boolean usePasswordGrant = settings.oauthUsername() != null && settings.oauthPassword() != null;
        StringBuilder json = new StringBuilder("{");
        json.append("\"grant_type\":\"").append(usePasswordGrant ? "password" : "client_credentials").append("\",");
        json.append("\"client_id\":\"").append(escapeJson(settings.oauthClientId())).append("\",");
        json.append("\"client_secret\":\"").append(escapeJson(settings.oauthClientSecret())).append("\",");
        json.append("\"scope\":\"").append(escapeJson(settings.oauthScope())).append("\"");
        if (usePasswordGrant) {
            json.append(",\"username\":\"").append(escapeJson(settings.oauthUsername())).append("\"");
            json.append(",\"password\":\"").append(escapeJson(settings.oauthPassword())).append("\"");
        }
        json.append("}");
        return json.toString();
    }

    private static String escapeJson(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}