package com.parkpulse.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.dns.DnsManagerClient;
import com.parkpulse.integration.dns.DnsProperties;
import com.parkpulse.repository.SourceRecordRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serviço responsável por resolver divergências {@code DNS_DUPLICATE_IP} via WinRM e limpeza local. */
@Service
public class DnsDuplicateIpResolutionService {

    private static final Logger log = LoggerFactory.getLogger(DnsDuplicateIpResolutionService.class);
    private static final List<String> SINGLE_IP_FIELDS = List.of("ip", "ipAddress", "address");
    private static final List<String> ARRAY_IP_FIELDS = List.of("ips", "addresses");

    private final SourceRecordRepository sourceRecordRepository;
    private final DnsPayloadIpExtractor dnsPayloadIpExtractor;
    private final DnsConnectorConfigService dnsConnectorConfigService;
    private final DnsManagerClient dnsManagerClient;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public DnsDuplicateIpResolutionService(
            SourceRecordRepository sourceRecordRepository,
            DnsPayloadIpExtractor dnsPayloadIpExtractor,
            DnsConnectorConfigService dnsConnectorConfigService,
            DnsManagerClient dnsManagerClient,
            ObjectMapper objectMapper,
            Clock clock) {
        this.sourceRecordRepository = sourceRecordRepository;
        this.dnsPayloadIpExtractor = dnsPayloadIpExtractor;
        this.dnsConnectorConfigService = dnsConnectorConfigService;
        this.dnsManagerClient = dnsManagerClient;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** Indica se o conector DNS via WinRM está ativo e pronto para executar exclusões remotas. */
    @Transactional(readOnly = true)
    public boolean isWinRmAvailable() {
        return dnsConnectorConfigService.resolveRuntimeSettings()
                .map(DnsProperties::winrmEnabled)
                .orElse(false);
    }

    /**
     * Identifica IPs DNS duplicados entre máquinas, remove os registros mais antigos via WinRM
     * (preservando o mais recente) e atualiza o estado local dos {@link SourceRecord}s correspondentes.
     */
    @Transactional
    public DnsDuplicateIpResolutionResult resolveAllDuplicateIps() {
        Optional<DnsProperties> settingsOpt = dnsConnectorConfigService.resolveRuntimeSettings();
        if (settingsOpt.isEmpty() || !settingsOpt.get().winrmEnabled()) {
            return DnsDuplicateIpResolutionResult.winrmNotConfigured();
        }
        DnsProperties settings = settingsOpt.get();
        Map<String, List<SourceRecord>> duplicatesByIp = findDuplicateRecordsByIp();
        if (duplicatesByIp.isEmpty()) {
            return new DnsDuplicateIpResolutionResult(true, 0, 0, 0, List.of(), List.of());
        }

        int resolvedIpsCount = 0;
        int removedRecordsCount = 0;
        List<String> manualReviewIps = new ArrayList<>();
        List<String> failedEntries = new ArrayList<>();

        for (Map.Entry<String, List<SourceRecord>> entry : duplicatesByIp.entrySet()) {
            String ip = entry.getKey();
            List<SourceRecord> group = entry.getValue();

            if (group.stream().anyMatch(r -> r.getLastSeenAt() == null)) {
                manualReviewIps.add(ip + " (ausência de timestamp confiável / registro estático — revisão manual necessária)");
                continue;
            }

            Instant maxLastSeen = group.stream()
                    .map(SourceRecord::getLastSeenAt)
                    .max(Instant::compareTo)
                    .orElseThrow();
            long winnersCount = group.stream()
                    .filter(r -> r.getLastSeenAt().equals(maxLastSeen))
                    .count();
            if (winnersCount > 1) {
                manualReviewIps.add(ip + " (empate no timestamp mais recente — revisão manual necessária)");
                continue;
            }

            boolean ipFullyResolved = true;
            for (SourceRecord record : group) {
                if (record.getLastSeenAt().equals(maxLastSeen)) {
                    continue;
                }
                String hostname = record.getMachine().getHostname();
                try {
                    dnsManagerClient.removeHostARecord(hostname, ip, settings);
                    updateLocalSourceRecord(record, ip);
                    removedRecordsCount++;
                } catch (RuntimeException ex) {
                    ipFullyResolved = false;
                    log.warn("Falha ao remover registro DNS duplicado {} ({}): {}", hostname, ip, ex.getMessage());
                    failedEntries.add(hostname + " (" + ip + "): " + ex.getMessage());
                }
            }
            if (ipFullyResolved) {
                resolvedIpsCount++;
            }
        }

        return new DnsDuplicateIpResolutionResult(
                true,
                duplicatesByIp.size(),
                resolvedIpsCount,
                removedRecordsCount,
                List.copyOf(manualReviewIps),
                List.copyOf(failedEntries));
    }

    private Map<String, List<SourceRecord>> findDuplicateRecordsByIp() {
        List<SourceRecord> dnsRecords = sourceRecordRepository.findBySourceType(SourceType.DNS);
        Map<String, List<SourceRecord>> byIp = new LinkedHashMap<>();
        Map<String, Set<Long>> machineIdsByIp = new LinkedHashMap<>();
        for (SourceRecord record : dnsRecords) {
            Long machineId = record.getMachine().getId();
            for (String ip : dnsPayloadIpExtractor.extractIps(record.getRawPayload())) {
                byIp.computeIfAbsent(ip, ignored -> new ArrayList<>()).add(record);
                machineIdsByIp.computeIfAbsent(ip, ignored -> new HashSet<>()).add(machineId);
            }
        }
        Map<String, List<SourceRecord>> duplicates = new LinkedHashMap<>();
        for (Map.Entry<String, List<SourceRecord>> entry : byIp.entrySet()) {
            if (machineIdsByIp.getOrDefault(entry.getKey(), Set.of()).size() >= 2) {
                duplicates.put(entry.getKey(), entry.getValue());
            }
        }
        return duplicates;
    }

    private void updateLocalSourceRecord(SourceRecord record, String removedIp) {
        Set<String> remainingIps = new HashSet<>(dnsPayloadIpExtractor.extractIps(record.getRawPayload()));
        remainingIps.remove(removedIp);
        if (remainingIps.isEmpty()) {
            sourceRecordRepository.delete(record);
            return;
        }
        String updatedPayload = removeIpFromPayload(record.getRawPayload(), removedIp);
        record.refreshSnapshot(record.getSourceStatus(), record.getLastSeenAt(), updatedPayload, clock.instant());
        sourceRecordRepository.save(record);
    }

    private String removeIpFromPayload(String rawPayload, String targetIp) {
        try {
            JsonNode root = objectMapper.readTree(rawPayload);
            if (!(root instanceof ObjectNode obj)) {
                return rawPayload;
            }
            String normalizedTarget = targetIp.trim().toLowerCase(Locale.ROOT);
            for (String field : SINGLE_IP_FIELDS) {
                JsonNode node = obj.get(field);
                if (node != null && node.isTextual()
                        && normalizedTarget.equals(node.asText().trim().toLowerCase(Locale.ROOT))) {
                    obj.remove(field);
                }
            }
            for (String field : ARRAY_IP_FIELDS) {
                JsonNode node = obj.get(field);
                if (node instanceof ArrayNode arrayNode) {
                    ArrayNode filtered = objectMapper.createArrayNode();
                    for (JsonNode element : arrayNode) {
                        if (element.isTextual()
                                && normalizedTarget.equals(element.asText().trim().toLowerCase(Locale.ROOT))) {
                            continue;
                        }
                        filtered.add(element);
                    }
                    obj.set(field, filtered);
                }
            }
            return objectMapper.writeValueAsString(obj);
        } catch (JsonProcessingException ex) {
            return rawPayload;
        }
    }
}
