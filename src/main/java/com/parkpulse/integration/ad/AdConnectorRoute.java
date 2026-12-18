package com.parkpulse.integration.ad;

import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.integration.orchestration.SyncSourceEndpoint;
import com.parkpulse.service.AdConnectorConfigService;
import java.util.List;
import java.util.Optional;
import org.apache.camel.builder.RouteBuilder;
import org.springframework.stereotype.Component;

/**
 * Rota Apache Camel isolada para coleta de computadores do Active Directory (LDAP)
 * e publicação de {@code AssetSnapshot} em {@code direct:reconcile}.
 */
@Component
public class AdConnectorRoute extends RouteBuilder implements SyncSourceEndpoint {

    public static final String DIRECT_SYNC_AD = "direct:sync-ad";
    public static final String ROUTE_ID_AD_SYNC = "ad-ldap-connector";

    private final AdConnectorConfigService configService;
    private final AdLdapClient ldapClient;
    private final AdSnapshotMapper snapshotMapper;

    public AdConnectorRoute(
            AdConnectorConfigService configService,
            AdLdapClient ldapClient,
            AdSnapshotMapper snapshotMapper) {
        this.configService = configService;
        this.ldapClient = ldapClient;
        this.snapshotMapper = snapshotMapper;
    }

    @Override
    public SourceType sourceType() {
        return SourceType.AD;
    }

    @Override
    public String endpointUri() {
        return DIRECT_SYNC_AD;
    }

    @Override
    public boolean enabled() {
        return configService.isEnabled();
    }

    /** Configura a rota {@code direct:sync-ad} com leitura dinâmica da configuração e envio para reconciliação. */
    @Override
    public void configure() {
        from(DIRECT_SYNC_AD)
                .routeId(ROUTE_ID_AD_SYNC)
                .setHeader(SyncOrchestratorRoute.HEADER_SOURCE_TYPE, constant(SourceType.AD))
                .process(exchange -> {
                    Optional<AdConnectionSettings> settings = configService.resolveRuntimeSettings();
                    if (settings.isEmpty()) {
                        exchange.getIn().setBody(List.of());
                    } else {
                        exchange.getIn().setBody(ldapClient.fetchComputers(settings.get()));
                    }
                })
                .split(body())
                .bean(snapshotMapper, "toSnapshot")
                .to(SyncOrchestratorRoute.DIRECT_RECONCILE);
    }
}
