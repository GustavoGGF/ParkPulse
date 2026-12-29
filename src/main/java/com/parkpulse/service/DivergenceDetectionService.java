package com.parkpulse.service;

import com.parkpulse.config.DivergenceProperties;
import com.parkpulse.domain.CustomConnectorConfig;
import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.repository.CustomConnectorConfigRepository;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.repository.SourceRecordRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serviço responsável por avaliar e consultar divergências entre fontes nativas e customizadas por máquina. */
@Service
public class DivergenceDetectionService {

    private static final Set<String> DISABLED_STATUSES = Set.of("DISABLED", "INACTIVE", "DECOMMISSIONED");
    private static final Set<String> EMPTY_DNS_STATUSES = Set.of("NOT_FOUND", "TIMEOUT", "ERROR");

    private final MachineRepository machineRepository;
    private final SourceRecordRepository sourceRecordRepository;
    private final DnsPayloadIpExtractor dnsPayloadIpExtractor;
    private final DivergenceProperties properties;
    private final Clock clock;
    private final CustomConnectorConfigRepository customConnectorConfigRepository;

    public DivergenceDetectionService(
            MachineRepository machineRepository,
            SourceRecordRepository sourceRecordRepository,
            DnsPayloadIpExtractor dnsPayloadIpExtractor,
            DivergenceProperties properties,
            Clock clock) {
        this(machineRepository, sourceRecordRepository, dnsPayloadIpExtractor, properties, clock, null);
    }

    @Autowired
    public DivergenceDetectionService(
            MachineRepository machineRepository,
            SourceRecordRepository sourceRecordRepository,
            DnsPayloadIpExtractor dnsPayloadIpExtractor,
            DivergenceProperties properties,
            Clock clock,
            CustomConnectorConfigRepository customConnectorConfigRepository) {
        this.machineRepository = machineRepository;
        this.sourceRecordRepository = sourceRecordRepository;
        this.dnsPayloadIpExtractor = dnsPayloadIpExtractor;
        this.properties = properties;
        this.clock = clock;
        this.customConnectorConfigRepository = customConnectorConfigRepository;
    }

    /** Avalia todas as máquinas cadastradas e retorna suas divergências consolidadas. */
    @Transactional(readOnly = true)
    public List<MachineDivergence> detectAll() {
        List<Machine> machines = machineRepository.findAll();
        List<SourceRecord> allRecords = sourceRecordRepository.findAll();
        List<CustomConnectorConfig> enabledCustom = loadEnabledCustomConnectors();
        Map<Long, List<SourceRecord>> recordsByMachine = allRecords.stream()
                .collect(Collectors.groupingBy(record -> record.getMachine().getId()));
        Set<String> duplicateDnsIps = findDuplicateDnsIps(
                allRecords.stream().filter(record -> record.getSourceType() == SourceType.DNS).toList());

        return machines.stream()
                .map(machine -> toMachineDivergence(
                        machine,
                        recordsByMachine.getOrDefault(machine.getId(), List.of()),
                        duplicateDnsIps,
                        enabledCustom))
                .toList();
    }

    /** Consulta divergências aplicando filtros opcionais por tipo, faixa de inatividade, fonte e hostname. */
    @Transactional(readOnly = true)
    public List<MachineDivergence> findByFilter(DivergenceFilter filter) {
        List<MachineDivergence> all = detectAll();
        if (filter == null) {
            return all;
        }
        String normalizedQuery = normalizeQuery(filter.hostnameQuery());
        return all.stream()
                .filter(item -> filter.divergenceType() == null
                        || item.divergences().contains(filter.divergenceType()))
                .filter(item -> filter.inactivityBand() == null
                        || item.machine().getInactivityBand() == filter.inactivityBand())
                .filter(item -> filter.sourceKey() == null
                        || item.presentSourceKeys().contains(filter.sourceKey()))
                .filter(item -> matchesHostnameQuery(item.machine(), normalizedQuery))
                .toList();
    }

    /** Avalia as divergências de uma máquina específica considerando IPs DNS duplicados e conectores customizados. */
    @Transactional(readOnly = true)
    public Optional<MachineDivergence> detectForMachine(Long machineId) {
        return machineRepository.findById(machineId).map(machine -> {
            List<SourceRecord> machineRecords = sourceRecordRepository.findByMachineId(machineId);
            Set<String> duplicateDnsIps = findDuplicateDnsIps(sourceRecordRepository.findBySourceType(SourceType.DNS));
            return toMachineDivergence(machine, machineRecords, duplicateDnsIps, loadEnabledCustomConnectors());
        });
    }

    /** Avalia as regras da matriz de divergências nativas para uma máquina sem contexto global de IPs duplicados. */
    public Set<DivergenceType> evaluate(Machine machine, List<SourceRecord> records) {
        return evaluate(machine, records, Set.of());
    }

    /** Avalia as regras da matriz de divergências nativas para uma máquina a partir de seus registros de fonte. */
    public Set<DivergenceType> evaluate(
            Machine machine, List<SourceRecord> records, Set<String> duplicateDnsIps) {
        List<SourceRecord> effectiveRecords = filterEffectiveRecords(records);
        Map<String, SourceRecord> byKey = indexLatestBySourceKey(effectiveRecords);
        return Set.copyOf(evaluateNative(byKey, duplicateDnsIps));
    }

    private EnumSet<DivergenceType> evaluateNative(
            Map<String, SourceRecord> byKey, Set<String> duplicateDnsIps) {
        SourceRecord ad = byKey.get(SourceType.AD.name());
        SourceRecord dns = byKey.get(SourceType.DNS.name());
        SourceRecord glpi = byKey.get(SourceType.GLPI.name());
        SourceRecord mesh = byKey.get(SourceType.MESHCENTRAL.name());

        EnumSet<DivergenceType> divergences = EnumSet.noneOf(DivergenceType.class);
        if (isActiveRecord(ad) && glpi == null) {
            divergences.add(DivergenceType.IN_AD_MISSING_GLPI);
        }
        if (dns != null && ad == null) {
            divergences.add(DivergenceType.IN_DNS_MISSING_AD);
        }
        if (glpi != null && ad == null) {
            divergences.add(DivergenceType.IN_GLPI_MISSING_AD);
        }
        if (mesh != null && ad == null) {
            divergences.add(DivergenceType.IN_MESHCENTRAL_MISSING_AD);
        }
        if ((isActiveRecord(ad) || isActiveRecord(glpi)) && mesh == null) {
            divergences.add(DivergenceType.MISSING_MESHCENTRAL_AGENT);
        }
        if ((isActiveRecord(ad) || isActiveRecord(glpi) || isActiveRecord(mesh)) && dns == null) {
            divergences.add(DivergenceType.MISSING_DNS);
        }
        if (ad != null && isDisabledStatus(ad.getSourceStatus()) && (isActiveRecord(glpi) || isActiveRecord(mesh))) {
            divergences.add(DivergenceType.DISABLED_IN_AD_ACTIVE_IN_OTHER);
        }
        if (isDnsStale(dns)) {
            divergences.add(DivergenceType.DNS_STALE);
        }
        if (hasDuplicateDnsIp(dns, duplicateDnsIps)) {
            divergences.add(DivergenceType.DNS_DUPLICATE_IP);
        }
        return divergences;
    }

    private List<CustomConnectorDivergence> evaluateCustom(
            Map<String, SourceRecord> byKey,
            List<CustomConnectorConfig> enabledCustom,
            EnumSet<DivergenceType> allTypes) {
        if (enabledCustom == null || enabledCustom.isEmpty()) {
            return List.of();
        }
        SourceRecord ad = byKey.get(SourceType.AD.name());
        List<CustomConnectorDivergence> result = new ArrayList<>();
        for (CustomConnectorConfig config : enabledCustom) {
            SourceRecord customRecord = byKey.get(config.getSourceKey());
            if (config.isAlertWhenMissingInConnector() && isActiveRecord(ad) && customRecord == null) {
                allTypes.add(DivergenceType.MISSING_IN_CUSTOM_CONNECTOR);
                result.add(new CustomConnectorDivergence(
                        DivergenceType.MISSING_IN_CUSTOM_CONNECTOR, config.getSourceKey(), config.getDisplayName()));
            }
            if (config.isAlertWhenMissingInAd() && customRecord != null && ad == null) {
                allTypes.add(DivergenceType.IN_CUSTOM_CONNECTOR_MISSING_AD);
                result.add(new CustomConnectorDivergence(
                        DivergenceType.IN_CUSTOM_CONNECTOR_MISSING_AD, config.getSourceKey(), config.getDisplayName()));
            }
            if (config.isAlertWhenDisabledInAdActiveHere()
                    && ad != null
                    && isDisabledStatus(ad.getSourceStatus())
                    && isActiveRecord(customRecord)) {
                allTypes.add(DivergenceType.DISABLED_IN_AD_ACTIVE_IN_CUSTOM_CONNECTOR);
                result.add(new CustomConnectorDivergence(
                        DivergenceType.DISABLED_IN_AD_ACTIVE_IN_CUSTOM_CONNECTOR,
                        config.getSourceKey(),
                        config.getDisplayName()));
            }
        }
        return result;
    }

    private MachineDivergence toMachineDivergence(
            Machine machine,
            List<SourceRecord> records,
            Set<String> duplicateDnsIps,
            List<CustomConnectorConfig> enabledCustom) {
        List<SourceRecord> effectiveRecords = filterEffectiveRecords(records);
        Map<String, SourceRecord> byKey = indexLatestBySourceKey(effectiveRecords);
        Set<SourceType> presentSources = effectiveRecords.stream()
                .map(SourceRecord::getSourceType)
                .filter(Objects::nonNull)
                .collect(Collectors.toUnmodifiableSet());
        Set<String> presentSourceKeys = effectiveRecords.stream()
                .map(SourceRecord::getSourceKey)
                .collect(Collectors.toUnmodifiableSet());
        EnumSet<DivergenceType> divergences = evaluateNative(byKey, duplicateDnsIps);
        List<CustomConnectorDivergence> customDivergences = evaluateCustom(byKey, enabledCustom, divergences);
        return new MachineDivergence(
                machine, presentSources, presentSourceKeys, Set.copyOf(divergences), customDivergences);
    }

    private List<CustomConnectorConfig> loadEnabledCustomConnectors() {
        return customConnectorConfigRepository == null
                ? List.of()
                : customConnectorConfigRepository.findByEnabledTrueOrderByDisplayNameAsc();
    }

    private List<SourceRecord> filterEffectiveRecords(List<SourceRecord> records) {
        return records == null ? List.of() : records.stream().filter(this::isEffectiveRecord).toList();
    }

    private boolean isEffectiveRecord(SourceRecord record) {
        if (record == null) {
            return false;
        }
        if (record.getSourceType() == SourceType.DNS) {
            String status = record.getSourceStatus();
            if (status != null
                    && EMPTY_DNS_STATUSES.contains(status.trim().toUpperCase(Locale.ROOT))
                    && dnsPayloadIpExtractor.extractIps(record.getRawPayload()).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private Map<String, SourceRecord> indexLatestBySourceKey(List<SourceRecord> records) {
        Map<String, SourceRecord> byKey = new LinkedHashMap<>();
        for (SourceRecord record : records) {
            byKey.merge(record.getSourceKey(), record, (existing, candidate) ->
                    candidate.getUpdatedAt().isAfter(existing.getUpdatedAt()) ? candidate : existing);
        }
        return byKey;
    }

    private Set<String> findDuplicateDnsIps(List<SourceRecord> dnsRecords) {
        Map<String, Set<Long>> machineIdsByIp = new HashMap<>();
        for (SourceRecord dnsRecord : dnsRecords) {
            Long machineId = dnsRecord.getMachine().getId();
            for (String ip : dnsPayloadIpExtractor.extractIps(dnsRecord.getRawPayload())) {
                machineIdsByIp.computeIfAbsent(ip, ignored -> new HashSet<>()).add(machineId);
            }
        }
        return machineIdsByIp.entrySet().stream()
                .filter(entry -> entry.getValue().size() >= 2)
                .map(Map.Entry::getKey)
                .collect(Collectors.toUnmodifiableSet());
    }

    private boolean isDnsStale(SourceRecord dns) {
        if (dns == null) {
            return false;
        }
        if (dns.getLastSeenAt() == null) {
            return true;
        }
        return Duration.between(dns.getLastSeenAt(), clock.instant()).toDays() > properties.dnsStaleDays();
    }

    private boolean hasDuplicateDnsIp(SourceRecord dns, Set<String> duplicateDnsIps) {
        if (dns == null || duplicateDnsIps == null || duplicateDnsIps.isEmpty()) {
            return false;
        }
        return dnsPayloadIpExtractor.extractIps(dns.getRawPayload()).stream()
                .anyMatch(duplicateDnsIps::contains);
    }

    private String normalizeQuery(String query) {
        return (query == null || query.isBlank()) ? null : query.trim().toLowerCase(Locale.ROOT);
    }

    private boolean matchesHostnameQuery(Machine machine, String normalizedQuery) {
        if (normalizedQuery == null) {
            return true;
        }
        String hostname = machine.getHostname();
        if (hostname != null && hostname.toLowerCase(Locale.ROOT).contains(normalizedQuery)) {
            return true;
        }
        String fqdn = machine.getFqdn();
        return fqdn != null && fqdn.toLowerCase(Locale.ROOT).contains(normalizedQuery);
    }

    private boolean isActiveRecord(SourceRecord record) {
        return record != null && !isDisabledStatus(record.getSourceStatus());
    }

    private boolean isDisabledStatus(String status) {
        return status != null && DISABLED_STATUSES.contains(status.trim().toUpperCase(Locale.ROOT));
    }
}
