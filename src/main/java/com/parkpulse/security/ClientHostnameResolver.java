package com.parkpulse.security;

import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.repository.SourceRecordRepository;
import com.parkpulse.service.DnsPayloadIpExtractor;
import java.net.InetAddress;
import java.time.Instant;
import java.util.Comparator;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolve o nome da máquina (hostname) a partir do endereço IP do cliente,
 * priorizando o inventário do ParkPulse e usando DNS reverso como fallback.
 */
@Component
public class ClientHostnameResolver {

    private final SourceRecordRepository sourceRecordRepository;
    private final DnsPayloadIpExtractor dnsPayloadIpExtractor;
    private final Function<String, String> reverseDnsLookup;

    @Autowired
    public ClientHostnameResolver(
            SourceRecordRepository sourceRecordRepository,
            DnsPayloadIpExtractor dnsPayloadIpExtractor) {
        this(sourceRecordRepository, dnsPayloadIpExtractor, ClientHostnameResolver::defaultReverseDnsLookup);
    }

    ClientHostnameResolver(
            SourceRecordRepository sourceRecordRepository,
            DnsPayloadIpExtractor dnsPayloadIpExtractor,
            Function<String, String> reverseDnsLookup) {
        this.sourceRecordRepository = sourceRecordRepository;
        this.dnsPayloadIpExtractor = dnsPayloadIpExtractor;
        this.reverseDnsLookup = reverseDnsLookup;
    }

    /**
     * Resolve o hostname e, quando disponível no inventário, o identificador da máquina.
     */
    @Transactional(readOnly = true)
    public ResolvedHost resolve(String ipAddress) {
        if (ipAddress == null || ipAddress.isBlank() || ClientIpResolver.UNKNOWN_IP.equals(ipAddress)) {
            return ResolvedHost.UNRESOLVED;
        }
        String normalizedIp = ipAddress.trim().toLowerCase(Locale.ROOT);
        Optional<ResolvedHost> inventoryHost = findInInventory(normalizedIp);
        if (inventoryHost.isPresent()) {
            return inventoryHost.get();
        }
        return lookupReverseDns(ipAddress.trim());
    }

    private Optional<ResolvedHost> findInInventory(String normalizedIp) {
        try {
            return sourceRecordRepository.findAllWithMachine().stream()
                    .filter(record -> containsIp(record, normalizedIp))
                    .filter(record -> hasValidHostname(record.getMachine()))
                    .max(Comparator.comparing(
                            SourceRecord::getLastSeenAt,
                            Comparator.nullsLast(Comparator.naturalOrder())))
                    .map(record -> new ResolvedHost(
                            record.getMachine().getHostname(),
                            record.getMachine().getId()));
        } catch (RuntimeException ex) {
            return Optional.empty();
        }
    }

    private boolean containsIp(SourceRecord record, String normalizedIp) {
        if (record == null || record.getRawPayload() == null) {
            return false;
        }
        Set<String> ips = dnsPayloadIpExtractor.extractIps(record.getRawPayload());
        return ips.contains(normalizedIp);
    }

    private boolean hasValidHostname(Machine machine) {
        return machine != null && machine.getHostname() != null && !machine.getHostname().isBlank();
    }

    private ResolvedHost lookupReverseDns(String ipAddress) {
        try {
            String candidate = reverseDnsLookup.apply(ipAddress);
            if (candidate != null && !candidate.isBlank() && !candidate.equalsIgnoreCase(ipAddress)) {
                return new ResolvedHost(candidate.trim(), null);
            }
        } catch (RuntimeException ex) {
            return ResolvedHost.UNRESOLVED;
        }
        return ResolvedHost.UNRESOLVED;
    }

    private static String defaultReverseDnsLookup(String ipAddress) {
        try {
            return InetAddress.getByName(ipAddress).getCanonicalHostName();
        } catch (Exception ex) {
            return null;
        }
    }

    /** Resultado da resolução de hostname para um endereço IP. */
    public record ResolvedHost(String hostname, Long machineId) {
        public static final ResolvedHost UNRESOLVED = new ResolvedHost(null, null);
    }
}
