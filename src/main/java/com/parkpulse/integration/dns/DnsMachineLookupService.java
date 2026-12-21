package com.parkpulse.integration.dns;

import com.parkpulse.domain.Machine;
import com.parkpulse.integration.normalization.IdentityNormalizer;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Serviço que centraliza a resolução DNS ({@code A}/{@code PTR}) e a leitura do
 * {@code createTimeStamp} no Active Directory para uma máquina específica.
 */
@Service
public class DnsMachineLookupService {

    private static final Logger log = LoggerFactory.getLogger(DnsMachineLookupService.class);

    private final DnsLookupClient lookupClient;
    private final AdDnsTimestampClient adDnsTimestampClient;

    public DnsMachineLookupService(
            DnsLookupClient lookupClient,
            AdDnsTimestampClient adDnsTimestampClient) {
        this.lookupClient = lookupClient;
        this.adDnsTimestampClient = adDnsTimestampClient;
    }

    /** Executa lookup DNS completo de uma máquina sem rastreamento externo de IPs. */
    public DnsLookupResult lookupMachine(Machine machine, DnsProperties settings) {
        return lookupMachine(machine, settings, new LinkedHashSet<>());
    }

    /** Executa lookup DNS ({@code A}, {@code PTR} e {@code createTimeStamp}) para a máquina informada. */
    public DnsLookupResult lookupMachine(Machine machine, DnsProperties settings, Set<String> checkedIps) {
        String fqdn = resolveTargetFqdn(machine, settings);
        if (fqdn == null) {
            return null;
        }
        String hostname = machine.getHostname();
        Instant dnsTimestamp = adDnsTimestampClient.fetchCreateTimestamp(hostname, fqdn).orElse(null);
        try {
            List<String> ips = lookupClient.lookupA(fqdn, settings);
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
            String status = ex.getMessage() != null && ex.getMessage().toLowerCase().contains("timeout")
                    ? "TIMEOUT"
                    : "ERROR";
            return new DnsLookupResult(hostname, fqdn, List.of(), List.of(), false, status, ex.getMessage(), dnsTimestamp);
        }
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
