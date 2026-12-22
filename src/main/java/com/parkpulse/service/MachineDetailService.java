package com.parkpulse.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.dns.DnsLookupResult;
import com.parkpulse.integration.dns.DnsMachineLookupService;
import com.parkpulse.integration.dns.DnsProperties;
import com.parkpulse.integration.dns.DnsSnapshotMapper;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.repository.SourceRecordRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serviço responsável por montar o detalhe completo de uma máquina e atualizar seu DNS sob demanda. */
@Service
public class MachineDetailService {

    private final DivergenceDetectionService divergenceDetectionService;
    private final SourceRecordRepository sourceRecordRepository;
    private final MachineRepository machineRepository;
    private final DnsConnectorConfigService dnsConnectorConfigService;
    private final DnsMachineLookupService dnsMachineLookupService;
    private final DnsSnapshotMapper dnsSnapshotMapper;
    private final ReconciliationService reconciliationService;
    private final DnsPayloadIpExtractor dnsPayloadIpExtractor;
    private final GlpiConnectorConfigService glpiConnectorConfigService;
    private final GlpiMachineUrlBuilder glpiMachineUrlBuilder;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public MachineDetailService(
            DivergenceDetectionService divergenceDetectionService,
            SourceRecordRepository sourceRecordRepository,
            MachineRepository machineRepository,
            DnsConnectorConfigService dnsConnectorConfigService,
            DnsMachineLookupService dnsMachineLookupService,
            DnsSnapshotMapper dnsSnapshotMapper,
            ReconciliationService reconciliationService,
            DnsPayloadIpExtractor dnsPayloadIpExtractor,
            GlpiConnectorConfigService glpiConnectorConfigService,
            GlpiMachineUrlBuilder glpiMachineUrlBuilder,
            ObjectMapper objectMapper,
            Clock clock) {
        this.divergenceDetectionService = divergenceDetectionService;
        this.sourceRecordRepository = sourceRecordRepository;
        this.machineRepository = machineRepository;
        this.dnsConnectorConfigService = dnsConnectorConfigService;
        this.dnsMachineLookupService = dnsMachineLookupService;
        this.dnsSnapshotMapper = dnsSnapshotMapper;
        this.reconciliationService = reconciliationService;
        this.dnsPayloadIpExtractor = dnsPayloadIpExtractor;
        this.glpiConnectorConfigService = glpiConnectorConfigService;
        this.glpiMachineUrlBuilder = glpiMachineUrlBuilder;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** Busca os detalhes, divergências e resumo DNS de uma máquina pelo seu identificador. */
    @Transactional(readOnly = true)
    public Optional<MachineDetail> findDetail(Long machineId) {
        return divergenceDetectionService.detectForMachine(machineId).map(machineDivergence -> {
            List<SourceRecord> records = sourceRecordRepository.findByMachineId(machineId);
            Map<SourceType, SourceRecord> byType = new EnumMap<>(SourceType.class);
            for (SourceRecord record : records) {
                byType.merge(record.getSourceType(), record, (existing, candidate) ->
                        candidate.getUpdatedAt().isAfter(existing.getUpdatedAt()) ? candidate : existing);
            }
            DnsRecordSummary dnsSummary = parseDnsSummary(byType.get(SourceType.DNS));
            SourceRecord glpiRecord = byType.get(SourceType.GLPI);
            String glpiMachineUrl = glpiRecord == null
                    ? null
                    : glpiConnectorConfigService.resolveBaseUrl()
                            .map(baseUrl -> glpiMachineUrlBuilder.buildUrl(baseUrl, glpiRecord))
                            .orElse(null);
            DnsOfflineEstimate dnsOfflineEstimate = null;
            if (byType.get(SourceType.DNS) == null) {
                SourceRecord adRecord = byType.get(SourceType.AD);
                if (adRecord != null && adRecord.getLastSeenAt() != null) {
                    dnsOfflineEstimate = DnsOfflineEstimate.from(adRecord.getLastSeenAt(), Instant.now(clock));
                }
            }
            return new MachineDetail(
                    machineDivergence.machine(),
                    machineDivergence.divergences(),
                    Map.copyOf(byType),
                    dnsSummary,
                    glpiMachineUrl,
                    dnsOfflineEstimate);
        });
    }

    /** Executa verificação DNS/AD sob demanda para uma máquina, persiste o resultado e retorna o detalhe atualizado. */
    public Optional<MachineDetail> refreshDns(Long machineId) {
        Optional<Machine> machineOpt = machineRepository.findById(machineId);
        if (machineOpt.isEmpty()) {
            return Optional.empty();
        }
        Optional<DnsProperties> settingsOpt = dnsConnectorConfigService.resolveRuntimeSettings();
        if (settingsOpt.isPresent()) {
            DnsLookupResult result = dnsMachineLookupService.lookupMachine(machineOpt.get(), settingsOpt.get());
            if (result != null) {
                if (result.hasDnsData()) {
                    AssetSnapshot snapshot = dnsSnapshotMapper.toSnapshot(result);
                    reconciliationService.reconcile(snapshot);
                } else if ("NOT_FOUND".equalsIgnoreCase(result.status())) {
                    reconciliationService.removeSourceRecord(machineId, SourceType.DNS);
                }
            }
        }
        return findDetail(machineId);
    }

    DnsRecordSummary parseDnsSummary(SourceRecord dnsRecord) {
        if (dnsRecord == null) {
            return null;
        }
        String rawPayload = dnsRecord.getRawPayload();
        List<String> ips = List.copyOf(dnsPayloadIpExtractor.extractIps(rawPayload));
        Instant dnsTimestamp = null;
        String status = dnsRecord.getSourceStatus();
        String errorMessage = null;
        if (rawPayload != null && !rawPayload.isBlank()) {
            try {
                JsonNode root = objectMapper.readTree(rawPayload);
                if (root != null && root.isObject()) {
                    dnsTimestamp = parseInstant(root.get("dnsTimestamp"));
                    if (status == null || status.isBlank()) {
                        status = textOrNull(root.get("status"));
                    }
                    errorMessage = textOrNull(root.get("error"));
                }
            } catch (JsonProcessingException ignored) {
                // Mantém apenas os dados já disponíveis no SourceRecord.
            }
        }
        return new DnsRecordSummary(ips, dnsTimestamp, status, errorMessage);
    }

    private static Instant parseInstant(JsonNode node) {
        String text = textOrNull(node);
        if (text == null) {
            return null;
        }
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private static String textOrNull(JsonNode node) {
        if (node == null || !node.isTextual()) {
            return null;
        }
        String value = node.asText().trim();
        return value.isEmpty() ? null : value;
    }
}
