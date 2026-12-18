package com.parkpulse.integration.dns;

import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.normalization.IdentityNormalizer;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.integration.orchestration.SyncSourceEndpoint;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.service.DnsConnectorConfigService;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.apache.camel.builder.RouteBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Rota Apache Camel isolada para resolução DNS direta ({@code A}) e reversa ({@code PTR})
 * com publicação de {@code AssetSnapshot} em {@code direct:reconcile}.
 */
@Component
public class DnsConnectorRoute extends RouteBuilder implements SyncSourceEndpoint {

    private static final Logger log = LoggerFactory.getLogger(DnsConnectorRoute.class);

    public static final String DIRECT_SYNC_DNS = "direct:sync-dns";
    public static final String ROUTE_ID_DNS_SYNC = "dns-lookup-connector";

    private final DnsConnectorConfigService configService;
    private final DnsLookupClient lookupClient;
    private final MachineRepository machineRepository;
    private final DnsSnapshotMapper snapshotMapper;

    public DnsConnectorRoute(
            DnsConnectorConfigService configService,
            DnsLookupClient lookupClient,
            MachineRepository machineRepository,
            DnsSnapshotMapper snapshotMapper) {
        this.configService = configService;
        this.lookupClient = lookupClient;
        this.machineRepository = machineRepository;
        this.snapshotMapper = snapshotMapper;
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
                    Optional<DnsProperties> settings = configService.resolveRuntimeSettings();
                    if (settings.isEmpty()) {
                        exchange.getIn().setBody(List.of());
                        return;
                    }
                    exchange.getIn().setBody(executeDnsSync(settings.get()));
                })
                .split(body())
                    .bean(snapshotMapper, "toSnapshot")
                    .to(SyncOrchestratorRoute.DIRECT_RECONCILE)
                .end();
    }

    private List<DnsLookupResult> executeDnsSync(DnsProperties settings) {
        List<DnsLookupResult> results = new ArrayList<>();
        Set<String> checkedIps = new LinkedHashSet<>();

        for (Machine machine : machineRepository.findAll()) {
            String fqdn = resolveTargetFqdn(machine, settings);
            if (fqdn == null) {
                continue;
            }
            DnsLookupResult result = resolveMachine(machine.getHostname(), fqdn, settings, checkedIps);
            results.add(result);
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

    private DnsLookupResult resolveMachine(
            String hostname, String fqdn, DnsProperties settings, Set<String> checkedIps) {
        try {
            List<String> ips = lookupClient.lookupA(fqdn, settings);
            if (ips.isEmpty()) {
                return new DnsLookupResult(hostname, fqdn, List.of(), List.of(), false, "NOT_FOUND", null);
            }
            Set<String> ptrHosts = new LinkedHashSet<>();
            for (String ip : ips) {
                checkedIps.add(ip);
                ptrHosts.addAll(lookupClient.lookupPtr(ip, settings));
            }
            boolean orphan = !ptrHosts.isEmpty() && ptrHosts.stream()
                    .noneMatch(ptr -> matchesHostname(ptr, hostname, fqdn));
            String status = orphan ? "ORPHAN_PTR" : "RESOLVED";
            return new DnsLookupResult(hostname, fqdn, ips, List.copyOf(ptrHosts), orphan, status, null);
        } catch (RuntimeException ex) {
            log.warn("Falha no lookup DNS para {}: {}", fqdn, ex.getMessage());
            String status = ex.getMessage() != null && ex.getMessage().toLowerCase().contains("timeout")
                    ? "TIMEOUT"
                    : "ERROR";
            return new DnsLookupResult(hostname, fqdn, List.of(), List.of(), false, status, ex.getMessage());
        }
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

    private static String resolveTargetFqdn(Machine machine, DnsProperties settings) {
        if (machine.getFqdn() != null && !machine.getFqdn().isBlank()) {
            return machine.getFqdn().trim();
        }
        String host = machine.getHostname();
        if (host == null || host.isBlank()) {
            return null;
        }
        String zone = settings.normalizedDefaultZone();
        return zone != null ? host.trim() + "." + zone : host.trim();
    }

    private static boolean matchesHostname(String ptrHost, String hostname, String fqdn) {
        String normPtr = IdentityNormalizer.normalizeHostname(ptrHost);
        String normHost = IdentityNormalizer.normalizeHostname(hostname);
        String normFqdn = IdentityNormalizer.normalizeFqdn(fqdn);
        if (normPtr != null && normPtr.equalsIgnoreCase(normHost)) {
            return true;
        }
        return normFqdn != null && normFqdn.equalsIgnoreCase(IdentityNormalizer.normalizeFqdn(ptrHost));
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
