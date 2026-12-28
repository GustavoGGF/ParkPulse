package com.parkpulse.integration.dns;

import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncRun;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.integration.orchestration.SyncSourceEndpoint;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.service.DnsConnectorConfigService;
import com.parkpulse.service.ReconciliationService;
import com.parkpulse.service.SyncRunService;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.camel.builder.RouteBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Rota Apache Camel isolada para resolução DNS direta ({@code A}) via DNS Manager (WinRM)
 * e reversa ({@code PTR}) com publicação de {@code AssetSnapshot} em {@code direct:reconcile}.
 */
@Component
public class DnsConnectorRoute extends RouteBuilder implements SyncSourceEndpoint {

    private static final Logger log = LoggerFactory.getLogger(DnsConnectorRoute.class);

    public static final String DIRECT_SYNC_DNS = "direct:sync-dns";
    public static final String ROUTE_ID_DNS_SYNC = "dns-lookup-connector";

    private final DnsConnectorConfigService configService;
    private final DnsLookupClient lookupClient;
    private final DnsManagerClient dnsManagerClient;
    private final DnsMachineLookupService machineLookupService;
    private final MachineRepository machineRepository;
    private final DnsSnapshotMapper snapshotMapper;
    private final ReconciliationService reconciliationService;
    private final SyncRunService syncRunService;

    public DnsConnectorRoute(
            DnsConnectorConfigService configService,
            DnsLookupClient lookupClient,
            DnsManagerClient dnsManagerClient,
            DnsMachineLookupService machineLookupService,
            MachineRepository machineRepository,
            DnsSnapshotMapper snapshotMapper,
            ReconciliationService reconciliationService,
            SyncRunService syncRunService) {
        this.configService = configService;
        this.lookupClient = lookupClient;
        this.dnsManagerClient = dnsManagerClient;
        this.machineLookupService = machineLookupService;
        this.machineRepository = machineRepository;
        this.snapshotMapper = snapshotMapper;
        this.reconciliationService = reconciliationService;
        this.syncRunService = syncRunService;
    }

    @Override
    public SourceType sourceType() {
        return SourceType.DNS;
    }

    @Override
    public String endpointUri() {
        return DIRECT_SYNC_DNS;
    }

    @Override
    public boolean enabled() {
        return configService.isEnabled();
    }

    /** Configura a rota Camel {@code direct:sync-dns} para resolução A/PTR e envio para reconciliação. */
    @Override
    public void configure() {
        from(DIRECT_SYNC_DNS)
                .routeId(ROUTE_ID_DNS_SYNC)
                .setHeader(SyncOrchestratorRoute.HEADER_SOURCE_TYPE, constant(SourceType.DNS))
                .process(exchange -> {
                    @SuppressWarnings("unchecked")
                    Map<SourceType, Long> preCreatedRunIds = exchange.getIn()
                            .getHeader(SyncOrchestratorRoute.HEADER_PRECREATED_RUN_IDS, Map.class);
                    Optional<DnsProperties> settings = configService.resolveRuntimeSettings();
                    if (settings.isEmpty()) {
                        Long preCreatedId = preCreatedRunIds != null ? preCreatedRunIds.get(SourceType.DNS) : null;
                        if (preCreatedId != null) {
                            syncRunService.finishRun(preCreatedId, 0, 0, null);
                        }
                        exchange.getIn().setBody(List.of());
                        return;
                    }
                    Long runId = syncRunService.resolveOrStartRunId(SourceType.DNS, preCreatedRunIds);
                    if (runId != null) {
                        exchange.getIn().setHeader(SyncOrchestratorRoute.HEADER_SYNC_RUN_ID, runId);
                        exchange.setProperty(SyncOrchestratorRoute.HEADER_SYNC_RUN_ID, runId);
                    }
                    exchange.setProperty(SyncOrchestratorRoute.PROP_PROCESSED_COUNT, new AtomicInteger(0));
                    exchange.getIn().setBody(executeDnsSync(settings.get()));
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
                    })
                .end()
                .process(exchange -> {
                    Long runId = exchange.getProperty(SyncOrchestratorRoute.HEADER_SYNC_RUN_ID, Long.class);
                    if (runId != null) {
                        AtomicInteger counter = exchange.getProperty(
                                SyncOrchestratorRoute.PROP_PROCESSED_COUNT, AtomicInteger.class);
                        int processed = counter != null ? counter.get() : 0;
                        syncRunService.finishRun(runId, processed, 0, null);
                    }
                });
    }

    private List<DnsLookupResult> executeDnsSync(DnsProperties settings) {
        List<DnsLookupResult> results = new ArrayList<>();
        Set<String> checkedIps = new LinkedHashSet<>();
        Map<String, List<DnsManagerRecord>> zoneRecords = null;
        if (settings.winrmEnabled()) {
            zoneRecords = dnsManagerClient.fetchZoneARecords(settings);
        }

        for (Machine machine : machineRepository.findAll()) {
            DnsLookupResult result = machineLookupService.lookupMachine(machine, settings, checkedIps, zoneRecords);
            if (result == null) {
                continue;
            }
            if (result.hasDnsData()) {
                results.add(result);
            } else if ("NOT_FOUND".equalsIgnoreCase(result.status())) {
                if (machine.getId() != null) {
                    reconciliationService.removeSourceRecord(machine.getId(), SourceType.DNS);
                }
            }
        }

        for (String cidr : settings.parsedReverseSubnets()) {
            for (String ip : expandIpv4Cidr(cidr)) {
                if (checkedIps.contains(ip)) {
                    continue;
                }
                checkedIps.add(ip);
                DnsLookupResult orphanResult = resolveOrphanPtr(ip, settings);
                if (orphanResult != null) {
                    results.add(orphanResult);
                }
            }
        }
        return results;
    }

    private DnsLookupResult resolveOrphanPtr(String ip, DnsProperties settings) {
        try {
            List<String> ptrHosts = lookupClient.lookupPtr(ip, settings);
            if (ptrHosts.isEmpty()) {
                return null;
            }
            String primaryPtr = ptrHosts.getFirst();
            return new DnsLookupResult(primaryPtr, primaryPtr, List.of(ip), ptrHosts, true, "ORPHAN_PTR", null);
        } catch (RuntimeException ex) {
            log.warn("Falha no lookup PTR reverso para {}: {}", ip, ex.getMessage());
            return null;
        }
    }

    static List<String> expandIpv4Cidr(String cidr) {
        String[] parts = cidr.split("/");
        if (parts.length != 2) {
            return List.of();
        }
        try {
            int prefix = Integer.parseInt(parts[1].trim());
            if (prefix < 24 || prefix > 32) {
                return List.of();
            }
            String[] octets = parts[0].trim().split("\\.");
            if (octets.length != 4) {
                return List.of();
            }
            int ipInt = 0;
            for (String octet : octets) {
                int val = Integer.parseInt(octet);
                if (val < 0 || val > 255) {
                    return List.of();
                }
                ipInt = (ipInt << 8) | val;
            }
            int mask = prefix == 0 ? 0 : (-1 << (32 - prefix));
            int network = ipInt & mask;
            int hostCount = 1 << (32 - prefix);
            List<String> ips = new ArrayList<>(hostCount);
            for (int i = 0; i < hostCount; i++) {
                int current = network + i;
                ips.add(((current >>> 24) & 0xFF) + "."
                        + ((current >>> 16) & 0xFF) + "."
                        + ((current >>> 8) & 0xFF) + "."
                        + (current & 0xFF));
            }
            return ips;
        } catch (NumberFormatException ex) {
            return List.of();
        }
    }
}
