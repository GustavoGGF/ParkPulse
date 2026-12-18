package com.parkpulse.integration.glpi;

import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.integration.orchestration.SyncSourceEndpoint;
import java.util.List;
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

    private final GlpiProperties properties;
    private final GlpiResponseParser responseParser;
    private final GlpiSnapshotMapper snapshotMapper;

    public GlpiConnectorRoute(
            GlpiProperties properties,
            GlpiResponseParser responseParser,
            GlpiSnapshotMapper snapshotMapper) {
        this.properties = properties;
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
        return properties.enabled() && properties.isConfigured();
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
                .filter(exchange -> enabled())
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
                        int offset = exchange.getProperty(PROP_OFFSET, Integer.class);
                        int end = offset + properties.pageSize() - 1;
                        exchange.setProperty(PROP_RANGE, offset + "-" + end);
                    })
                    .to(DIRECT_GLPI_FETCH_COMPUTERS)
                    .process(exchange -> {
                        String body = exchange.getIn().getBody(String.class);
                        List<GlpiComputerEntry> entries = responseParser.parseComputers(body);
                        int offset = exchange.getProperty(PROP_OFFSET, Integer.class);
                        exchange.setProperty(PROP_HAS_MORE, entries.size() >= properties.pageSize());
                        exchange.setProperty(PROP_OFFSET, offset + properties.pageSize());
                        exchange.getIn().setBody(entries);
                    })
                    .split(body())
                        .bean(snapshotMapper, "toSnapshot")
                        .to(SyncOrchestratorRoute.DIRECT_RECONCILE)
                    .end()
                .end();
    }

    private void configureHttpSubRoutes() {
        String timeoutParams = "bridgeEndpoint=true"
                + "&connectTimeout=" + properties.connectTimeoutMs()
                + "&soTimeout=" + properties.readTimeoutMs();

        from(DIRECT_GLPI_INIT_SESSION)
                .routeId(ROUTE_ID_GLPI_INIT)
                .setHeader(Exchange.HTTP_METHOD, constant("GET"))
                .setHeader("App-Token", () -> properties.appToken())
                .setHeader("Authorization", () -> "user_token " + properties.userToken())
                .toD(properties.baseUrl() + "/initSession?" + timeoutParams);

        from(DIRECT_GLPI_FETCH_COMPUTERS)
                .routeId(ROUTE_ID_GLPI_FETCH)
                .setHeader(Exchange.HTTP_METHOD, constant("GET"))
                .setHeader("App-Token", () -> properties.appToken())
                .setHeader("Session-Token", exchangeProperty(PROP_SESSION_TOKEN))
                .toD(properties.baseUrl() + "/Computer?range=${exchangeProperty." + PROP_RANGE + "}&" + timeoutParams);

        from(DIRECT_GLPI_KILL_SESSION)
                .routeId(ROUTE_ID_GLPI_KILL)
                .setHeader(Exchange.HTTP_METHOD, constant("GET"))
                .setHeader("App-Token", () -> properties.appToken())
                .setHeader("Session-Token", exchangeProperty(PROP_SESSION_TOKEN))
                .toD(properties.baseUrl() + "/killSession?" + timeoutParams);
    }
}