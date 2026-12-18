package com.parkpulse.integration.glpi;

import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.integration.orchestration.SyncSourceEndpoint;
import com.parkpulse.service.GlpiConnectorConfigService;
import java.util.List;
import java.util.Optional;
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

    public static final String ROUTE_ID_GLPI_SYNC = "glpi-rest-connector";
    public static final String ROUTE_ID_GLPI_INIT = "glpi-init-session";
    public static final String ROUTE_ID_GLPI_PAGINATE = "glpi-paginate";
    public static final String ROUTE_ID_GLPI_FETCH = "glpi-fetch-computers-page";
    public static final String ROUTE_ID_GLPI_KILL = "glpi-kill-session";

    public static final String PROP_SESSION_TOKEN = "glpiSessionToken";
    public static final String PROP_RANGE = "glpiRange";
    public static final String PROP_OFFSET = "glpiOffset";
    public static final String PROP_HAS_MORE = "glpiHasMore";

    private final GlpiConnectorConfigService configService;
    private final GlpiResponseParser responseParser;
    private final GlpiSnapshotMapper snapshotMapper;

    public GlpiConnectorRoute(
            GlpiConnectorConfigService configService,
            GlpiResponseParser responseParser,
            GlpiSnapshotMapper snapshotMapper) {
        this.configService = configService;
        this.responseParser = responseParser;
        this.snapshotMapper = snapshotMapper;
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
                    Optional<GlpiProperties> settings = configService.resolveRuntimeSettings();
                    exchange.setProperty("glpiRuntimeSettings", settings.orElse(null));
                })
                .filter(exchangeProperty("glpiRuntimeSettings").isNotNull())
                    .to(DIRECT_GLPI_INIT_SESSION)
                    .process(exchange -> {
                        String body = exchange.getIn().getBody(String.class);
                        String sessionToken = responseParser.extractSessionToken(body);
                        exchange.setProperty(PROP_SESSION_TOKEN, sessionToken);
                        exchange.setProperty(PROP_OFFSET, 0);
                        exchange.setProperty(PROP_HAS_MORE, true);
                    })
                    .to(DIRECT_GLPI_PAGINATE)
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
                    .process(exchange -> {
                        GlpiProperties settings = exchange.getProperty("glpiRuntimeSettings", GlpiProperties.class);
                        String body = exchange.getIn().getBody(String.class);
                        List<GlpiComputerEntry> entries = responseParser.parseComputers(body);
                        int offset = exchange.getProperty(PROP_OFFSET, Integer.class);
                        exchange.setProperty(PROP_HAS_MORE, entries.size() >= settings.pageSize());
                        exchange.setProperty(PROP_OFFSET, offset + settings.pageSize());
                        exchange.getIn().setBody(entries);
                    })
                    .split(body())
                        .bean(snapshotMapper, "toSnapshot")
                        .to(SyncOrchestratorRoute.DIRECT_RECONCILE)
                    .end()
                .end();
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
    }
}