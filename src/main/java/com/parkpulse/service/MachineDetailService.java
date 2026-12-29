package com.parkpulse.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.CustomConnectorConfig;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.dns.DnsLookupResult;
import com.parkpulse.integration.dns.DnsMachineLookupService;
import com.parkpulse.integration.dns.DnsProperties;
import com.parkpulse.integration.dns.DnsSnapshotMapper;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.repository.CustomConnectorConfigRepository;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.repository.SourceRecordRepository;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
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
    private final CustomConnectorConfigRepository customConnectorConfigRepository;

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
        this(
                divergenceDetectionService,
                sourceRecordRepository,
                machineRepository,
                dnsConnectorConfigService,
                dnsMachineLookupService,
                dnsSnapshotMapper,
                reconciliationService,
                dnsPayloadIpExtractor,
                glpiConnectorConfigService,
                glpiMachineUrlBuilder,
                objectMapper,
                clock,
                null);
    }

    @Autowired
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
            Clock clock,
            CustomConnectorConfigRepository customConnectorConfigRepository) {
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
        this.customConnectorConfigRepository = customConnectorConfigRepository;
    }

    /** Busca os detalhes, divergências, registros nativos e customizados de uma máquina. */
    @Transactional(readOnly = true)
    public Optional<MachineDetail> findDetail(Long machineId) {
        return divergenceDetectionService.detectForMachine(machineId).map(machineDivergence -> {
            List<SourceRecord> records = sourceRecordRepository.findByMachineId(machineId);
            Map<SourceType, SourceRecord> byType = new EnumMap<>(SourceType.class);
            Map<String, SourceRecord> customByKey = new LinkedHashMap<>();
            for (SourceRecord record : records) {
                if (record.getSourceType() != null) {
                    byType.merge(record.getSourceType(), record, (existing, candidate) ->
                            candidate.getUpdatedAt().isAfter(existing.getUpdatedAt()) ? candidate : existing);
                } else {
                    customByKey.merge(record.getSourceKey(), record, (existing, candidate) ->
                            candidate.getUpdatedAt().isAfter(existing.getUpdatedAt()) ? candidate : existing);
                }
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
            List<CustomSourceRecordView> customViews = buildCustomViews(machineDivergence.machine(), customByKey);
            return new MachineDetail(
                    machineDivergence.machine(),
                    machineDivergence.divergences(),
                    Map.copyOf(byType),
                    dnsSummary,
                    glpiMachineUrl,
                    dnsOfflineEstimate,
                    customViews,
                    machineDivergence.customDivergences());
        });
    }

    /** Executa verificação DNS/AD sob demanda para uma máquina e retorna o detalhe atualizado. */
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

    private List<CustomSourceRecordView> buildCustomViews(
            Machine machine, Map<String, SourceRecord> customByKey) {
        if (customByKey.isEmpty()) {
            return List.of();
        }
        Map<String, CustomConnectorConfig> configByKey = new LinkedHashMap<>();
        if (customConnectorConfigRepository != null) {
            for (CustomConnectorConfig config : customConnectorConfigRepository.findAll()) {
                configByKey.put(config.getSourceKey(), config);
            }
        }
        List<CustomSourceRecordView> views = new ArrayList<>();
        for (Map.Entry<String, SourceRecord> entry : customByKey.entrySet()) {
            CustomConnectorConfig config = configByKey.get(entry.getKey());
            String displayName = config != null ? config.getDisplayName() : entry.getKey();
            String category = config != null && config.getCategory() != null ? config.getCategory().getLabel() : "Outro";
            String externalUrl = resolveExternalUrl(
                    config != null ? config.getExternalUrlTemplate() : null, machine, entry.getValue());
            views.add(new CustomSourceRecordView(
                    entry.getKey(), displayName, category, entry.getValue(), externalUrl));
        }
        return views;
    }

    private String resolveExternalUrl(String template, Machine machine, SourceRecord record) {
        if (template == null || template.isBlank()) {
            return null;
        }
        String externalId = extractExternalId(record.getRawPayload());
        String resolved = template.trim()
                .replace("{externalId}", urlEncode(externalId))
                .replace("{hostname}", urlEncode(machine.getHostname()))
                .replace("{fqdn}", urlEncode(machine.getFqdn()));
        if (!resolved.startsWith("http://") && !resolved.startsWith("https://")) {
            return null;
        }
        return resolved;
    }

    private String extractExternalId(String rawPayload) {
        if (rawPayload == null || rawPayload.isBlank()) {
            return "";
        }
        try {
            JsonNode root = objectMapper.readTree(rawPayload);
            if (root != null && root.isObject()) {
                String value = textOrNull(root.get("externalId"));
                if (value != null) {
                    return value;
                }
                JsonNode idNode = root.get("id");
                if (idNode != null && !idNode.isNull()) {
                    return idNode.asText("");
                }
            }
        } catch (JsonProcessingException ignored) {
            return "";
        }
        return "";
    }

    private String urlEncode(String value) {
        return value == null ? "" : URLEncoder.encode(value, StandardCharsets.UTF_8);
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
