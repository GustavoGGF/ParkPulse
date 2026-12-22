package com.parkpulse.service;

import com.parkpulse.config.DivergenceProperties;
import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.repository.SourceRecordRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serviço responsável por avaliar e consultar divergências entre fontes por máquina. */
@Service
public class DivergenceDetectionService {

    private static final Set<String> DISABLED_STATUSES = Set.of("DISABLED", "INACTIVE", "DECOMMISSIONED");
    private static final Set<String> EMPTY_DNS_STATUSES = Set.of("NOT_FOUND", "TIMEOUT", "ERROR");

    private final MachineRepository machineRepository;
    private final SourceRecordRepository sourceRecordRepository;
    private final DnsPayloadIpExtractor dnsPayloadIpExtractor;
    private final DivergenceProperties properties;
    private final Clock clock;

    public DivergenceDetectionService(
            MachineRepository machineRepository,
            SourceRecordRepository sourceRecordRepository,
            DnsPayloadIpExtractor dnsPayloadIpExtractor,
            DivergenceProperties properties,
            Clock clock) {
        this.machineRepository = machineRepository;
        this.sourceRecordRepository = sourceRecordRepository;
        this.dnsPayloadIpExtractor = dnsPayloadIpExtractor;
        this.properties = properties;
        this.clock = clock;
    }

    /** Avalia todas as máquinas cadastradas e retorna suas divergências consolidadas. */
    @Transactional(readOnly = true)
    public List<MachineDivergence> detectAll() {
        List<Machine> machines = machineRepository.findAll();
        List<SourceRecord> allRecords = sourceRecordRepository.findAll();
        Map<Long, List<SourceRecord>> recordsByMachine = allRecords.stream()
                .collect(Collectors.groupingBy(record -> record.getMachine().getId()));
        Set<String> duplicateDnsIps = findDuplicateDnsIps(
                allRecords.stream().filter(record -> record.getSourceType() == SourceType.DNS).toList());

        return machines.stream()
                .map(machine -> toMachineDivergence(
                        machine, recordsByMachine.getOrDefault(machine.getId(), List.of()), duplicateDnsIps))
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
                .filter(item -> filter.sourceType() == null
                        || item.presentSources().contains(filter.sourceType()))
                .filter(item -> matchesHostnameQuery(item.machine(), normalizedQuery))
                .toList();
    }

    private String normalizeQuery(String query) {
        if (query == null || query.isBlank()) {
            return null;
        }
        return query.trim().toLowerCase(Locale.ROOT);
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

    /** Avalia as divergências de uma máquina específica considerando IPs DNS duplicados no parque. */
    @Transactional(readOnly = true)
    public Optional<MachineDivergence> detectForMachine(Long machineId) {
        return machineRepository.findById(machineId).map(machine -> {
            List<SourceRecord> machineRecords = sourceRecordRepository.findByMachineId(machineId);
            Set<String> duplicateDnsIps = findDuplicateDnsIps(sourceRecordRepository.findBySourceType(SourceType.DNS));
            return toMachineDivergence(machine, machineRecords, duplicateDnsIps);
        });
    }

    /** Avalia as regras da matriz de divergências para uma máquina sem contexto global de IPs duplicados. */
    public Set<DivergenceType> evaluate(Machine machine, List<SourceRecord> records) {
        return evaluate(machine, records, Set.of());
    }

    /** Avalia as regras da matriz de divergências para uma máquina a partir de seus registros de fonte. */
    public Set<DivergenceType> evaluate(
            Machine machine, List<SourceRecord> records, Set<String> duplicateDnsIps) {
        List<SourceRecord> effectiveRecords = records == null
                ? List.of()
                : records.stream().filter(this::isEffectiveRecord).toList();
        Map<SourceType, SourceRecord> byType = indexLatestBySourceType(effectiveRecords);
        SourceRecord ad = byType.get(SourceType.AD);
        SourceRecord dns = byType.get(SourceType.DNS);
        SourceRecord glpi = byType.get(SourceType.GLPI);
        SourceRecord mesh = byType.get(SourceType.MESHCENTRAL);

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
        return Set.copyOf(divergences);
    }

    private MachineDivergence toMachineDivergence(
            Machine machine, List<SourceRecord> records, Set<String> duplicateDnsIps) {
        List<SourceRecord> effectiveRecords = records == null
                ? List.of()
                : records.stream().filter(this::isEffectiveRecord).toList();
        Set<SourceType> presentSources = effectiveRecords.stream()
                .map(SourceRecord::getSourceType)
                .collect(Collectors.toUnmodifiableSet());
        Set<DivergenceType> divergences = evaluate(machine, effectiveRecords, duplicateDnsIps);
        return new MachineDivergence(machine, presentSources, divergences);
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

    private Map<SourceType, SourceRecord> indexLatestBySourceType(List<SourceRecord> records) {
        Map<SourceType, SourceRecord> byType = new EnumMap<>(SourceType.class);
        if (records == null) {
            return byType;
        }
        for (SourceRecord record : records) {
            byType.merge(record.getSourceType(), record, (existing, candidate) ->
                    candidate.getUpdatedAt().isAfter(existing.getUpdatedAt()) ? candidate : existing);
        }
        return byType;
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
        long days = Duration.between(dns.getLastSeenAt(), clock.instant()).toDays();
        return days > properties.dnsStaleDays();
    }

    private boolean hasDuplicateDnsIp(SourceRecord dns, Set<String> duplicateDnsIps) {
        if (dns == null || duplicateDnsIps == null || duplicateDnsIps.isEmpty()) {
            return false;
        }
        return dnsPayloadIpExtractor.extractIps(dns.getRawPayload()).stream()
                .anyMatch(duplicateDnsIps::contains);
    }

    private boolean isActiveRecord(SourceRecord record) {
        return record != null && !isDisabledStatus(record.getSourceStatus());
    }

    private boolean isDisabledStatus(String status) {
        return status != null && DISABLED_STATUSES.contains(status.trim().toUpperCase(Locale.ROOT));
    }
}