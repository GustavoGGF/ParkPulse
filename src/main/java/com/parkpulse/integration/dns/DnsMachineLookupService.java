package com.parkpulse.integration.dns;

import com.parkpulse.domain.Machine;
import com.parkpulse.integration.normalization.IdentityNormalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Serviço que centraliza a resolução DNS ({@code A}/{@code PTR}) utilizando o DNS Manager (WinRM)
 * como fonte principal de registros {@code A} e {@code Timestamp}, com fallback opcional para
 * lookup DNS tradicional via {@code dnsjava}.
 */
@Service
public class DnsMachineLookupService {

    private static final Logger log = LoggerFactory.getLogger(DnsMachineLookupService.class);

    private final DnsLookupClient lookupClient;
    private final DnsManagerClient dnsManagerClient;

    public DnsMachineLookupService(
            DnsLookupClient lookupClient,
            DnsManagerClient dnsManagerClient) {
        this.lookupClient = lookupClient;
        this.dnsManagerClient = dnsManagerClient;
    }

    /** Executa lookup DNS completo de uma máquina sem rastreamento externo de IPs. */
    public DnsLookupResult lookupMachine(Machine machine, DnsProperties settings) {
        return lookupMachine(machine, settings, new LinkedHashSet<>(), null);
    }

    /** Executa lookup DNS completo de uma máquina sem snapshot pré-carregado da zona. */
    public DnsLookupResult lookupMachine(Machine machine, DnsProperties settings, Set<String> checkedIps) {
        return lookupMachine(machine, settings, checkedIps, null);
    }

    /**
     * Executa lookup DNS ({@code A}, {@code PTR} e {@code Timestamp}) para a máquina informada.
     * Quando {@code zoneRecords} é fornecido e WinRM está ativo, evita múltiplas chamadas remotas.
     */
    public DnsLookupResult lookupMachine(
            Machine machine,
            DnsProperties settings,
            Set<String> checkedIps,
            Map<String, List<DnsManagerRecord>> zoneRecords) {
        String fqdn = resolveTargetFqdn(machine, settings);
        if (fqdn == null) {
            return null;
        }
        String hostname = machine.getHostname();
        Instant dnsTimestamp = null;
        try {
            List<String> ips;
            if (settings.winrmEnabled()) {
                List<DnsManagerRecord> records = resolveManagerRecords(hostname, fqdn, settings, zoneRecords);
                ips = extractIps(records);
                dnsTimestamp = extractLatestTimestamp(records);
            } else {
                ips = lookupClient.lookupA(fqdn, settings);
            }
            if (ips.isEmpty()) {
                return new DnsLookupResult(hostname, fqdn, List.of(), List.of(), false, "NOT_FOUND", null, dnsTimestamp);
            }
            Set<String> ptrHosts = new LinkedHashSet<>();
            for (String ip : ips) {
                checkedIps.add(ip);
                ptrHosts.addAll(lookupClient.lookupPtr(ip, settings));
            }
            boolean orphan = !ptrHosts.isEmpty() && ptrHosts.stream()
                    .noneMatch(ptr -> matchesHostname(ptr, hostname, fqdn));
            String status = orphan ? "ORPHAN_PTR" : "RESOLVED";
            return new DnsLookupResult(
                    hostname, fqdn, ips, List.copyOf(ptrHosts), orphan, status, null, dnsTimestamp);
        } catch (RuntimeException ex) {
            log.warn("Falha no lookup DNS para {}: {}", fqdn, ex.getMessage());
            String status = ex.getMessage() != null && ex.getMessage().toLowerCase(Locale.ROOT).contains("timeout")
                    ? "TIMEOUT"
                    : "ERROR";
            return new DnsLookupResult(hostname, fqdn, List.of(), List.of(), false, status, ex.getMessage(), dnsTimestamp);
        }
    }

    private List<DnsManagerRecord> resolveManagerRecords(
            String hostname,
            String fqdn,
            DnsProperties settings,
            Map<String, List<DnsManagerRecord>> zoneRecords) {
        String shortHost = WinRmDnsManagerClient.normalizeShortHost(
                hostname != null && !hostname.isBlank() ? hostname : fqdn,
                settings.normalizedDefaultZone());
        if (shortHost == null) {
            return List.of();
        }
        if (zoneRecords != null) {
            return zoneRecords.getOrDefault(shortHost, List.of());
        }
        return dnsManagerClient.fetchHostARecords(shortHost, settings);
    }

    private static List<String> extractIps(List<DnsManagerRecord> records) {
        Set<String> uniqueIps = new LinkedHashSet<>();
        for (DnsManagerRecord record : records) {
            if (record.ipv4Address() != null && !record.ipv4Address().isBlank()) {
                uniqueIps.add(record.ipv4Address().trim());
            }
        }
        return new ArrayList<>(uniqueIps);
    }

    private static Instant extractLatestTimestamp(List<DnsManagerRecord> records) {
        Instant latest = null;
        for (DnsManagerRecord record : records) {
            if (record.timestamp() != null && (latest == null || record.timestamp().isAfter(latest))) {
                latest = record.timestamp();
            }
        }
        return latest;
    }

    static String resolveTargetFqdn(Machine machine, DnsProperties settings) {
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
}
