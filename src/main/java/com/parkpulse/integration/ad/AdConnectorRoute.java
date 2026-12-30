package com.parkpulse.integration.ad;

import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncRun;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.integration.orchestration.SyncSourceEndpoint;
import com.parkpulse.service.AdConnectorConfigService;
import com.parkpulse.service.ReconciliationResult;
import com.parkpulse.service.ReconciliationService;
import com.parkpulse.service.SyncRunService;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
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
    private static final String PROP_SEEN_MACHINE_IDS = "ParkPulseAdSeenMachineIds";

    private final AdConnectorConfigService configService;
    private final AdLdapClient ldapClient;
    private final AdSnapshotMapper snapshotMapper;
    private final ReconciliationService reconciliationService;
    private final SyncRunService syncRunService;

    public AdConnectorRoute(
            AdConnectorConfigService configService,
            AdLdapClient ldapClient,
            AdSnapshotMapper snapshotMapper,
            ReconciliationService reconciliationService,
            SyncRunService syncRunService) {
        this.configService = configService;
        this.ldapClient = ldapClient;
        this.snapshotMapper = snapshotMapper;
        this.reconciliationService = reconciliationService;
        this.syncRunService = syncRunService;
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
                    Set<Long> seenMachineIds = ConcurrentHashMap.newKeySet();
                    exchange.setProperty(PROP_SEEN_MACHINE_IDS, seenMachineIds);
                    @SuppressWarnings("unchecked")
                    java.util.Map<SourceType, Long> preCreatedRunIds = exchange.getIn()
                            .getHeader(SyncOrchestratorRoute.HEADER_PRECREATED_RUN_IDS, java.util.Map.class);
                    Optional<AdConnectionSettings> settings = configService.resolveRuntimeSettings();
                    if (settings.isEmpty()) {
                        Long preCreatedId = preCreatedRunIds != null ? preCreatedRunIds.get(SourceType.AD) : null;
                        if (preCreatedId != null) {
                            syncRunService.finishRun(preCreatedId, 0, 0, null);
                        }
                        exchange.getIn().setBody(List.of());
                    } else {
                        Long runId = syncRunService.resolveOrStartRunId(SourceType.AD, preCreatedRunIds);
                        if (runId != null) {
                            exchange.getIn().setHeader(SyncOrchestratorRoute.HEADER_SYNC_RUN_ID, runId);
                            exchange.setProperty(SyncOrchestratorRoute.HEADER_SYNC_RUN_ID, runId);
                        }
                        exchange.setProperty(SyncOrchestratorRoute.PROP_PROCESSED_COUNT, new AtomicInteger(0));
                        AdConnectionSettings sanitized = JndiAdLdapClient.sanitizeSettings(settings.get());
                        exchange.getIn().setBody(ldapClient.fetchComputers(sanitized));
                    }
                })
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
                        reconciliationService.pruneStaleSourceRecords(SourceType.AD, seen);
                    }
                    Long runId = exchange.getProperty(SyncOrchestratorRoute.HEADER_SYNC_RUN_ID, Long.class);
                    if (runId != null) {
                        AtomicInteger counter = exchange.getProperty(
                                SyncOrchestratorRoute.PROP_PROCESSED_COUNT, AtomicInteger.class);
                        int processed = counter != null ? counter.get() : 0;
                        syncRunService.finishRun(runId, processed, 0, null);
                    }
                });
    }
}
