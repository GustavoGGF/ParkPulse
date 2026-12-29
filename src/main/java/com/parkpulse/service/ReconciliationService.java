package com.parkpulse.service;

import com.parkpulse.domain.CustomConnectorConfig;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.repository.CustomConnectorConfigRepository;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.repository.SourceRecordRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serviço responsável por reconciliar snapshots de ativos em máquinas e registros por fonte. */
@Service
public class ReconciliationService {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReconciliationService.class);

    private final MachineRepository machineRepository;
    private final SourceRecordRepository sourceRecordRepository;
    private final MachineMatcher machineMatcher;
    private final InactivityClassificationService inactivityClassificationService;
    private final Clock clock;
    private final CustomConnectorConfigRepository customConnectorConfigRepository;

    public ReconciliationService(
            MachineRepository machineRepository,
            SourceRecordRepository sourceRecordRepository,
            MachineMatcher machineMatcher,
            InactivityClassificationService inactivityClassificationService,
            Clock clock) {
        this(machineRepository, sourceRecordRepository, machineMatcher, inactivityClassificationService, clock, null);
    }

    @Autowired
    public ReconciliationService(
            MachineRepository machineRepository,
            SourceRecordRepository sourceRecordRepository,
            MachineMatcher machineMatcher,
            InactivityClassificationService inactivityClassificationService,
            Clock clock,
            CustomConnectorConfigRepository customConnectorConfigRepository) {
        this.machineRepository = machineRepository;
        this.sourceRecordRepository = sourceRecordRepository;
        this.machineMatcher = machineMatcher;
        this.inactivityClassificationService = inactivityClassificationService;
        this.clock = clock;
        this.customConnectorConfigRepository = customConnectorConfigRepository;
    }

    /** Reconcilia um {@link AssetSnapshot} usando a política padrão. */
    @Transactional
    public ReconciliationResult reconcile(AssetSnapshot snapshot) {
        return reconcileWithPolicy(snapshot, ReconciliationPolicy.DEFAULT);
    }

    /** Reconcilia um {@link AssetSnapshot} de forma idempotente respeitando a política da fonte. */
    @Transactional
    public ReconciliationResult reconcileWithPolicy(AssetSnapshot snapshot, ReconciliationPolicy policy) {
        Objects.requireNonNull(snapshot, "snapshot must not be null");
        ReconciliationPolicy effectivePolicy = policy != null ? policy : ReconciliationPolicy.DEFAULT;
        Instant now = clock.instant();
        Instant effectiveLastSeenAt = snapshot.lastSeenAt() != null ? snapshot.lastSeenAt() : now;

        Optional<Machine> existingMachine = machineMatcher.findMatch(snapshot);
        if (existingMachine.isEmpty() && !effectivePolicy.createMachineIfNotFound()) {
            return new ReconciliationResult(null, null, false, false);
        }

        boolean machineCreated = existingMachine.isEmpty();
        Machine machine = existingMachine
                .map(found -> updateExistingMachine(found, snapshot, effectiveLastSeenAt, now))
                .orElseGet(() -> createNewMachine(snapshot, effectiveLastSeenAt, now));
        Machine persistedMachine = machineRepository.save(machine);

        Optional<SourceRecord> existingRecord = findRecord(persistedMachine.getId(), snapshot.sourceKey());
        boolean sourceRecordCreated = existingRecord.isEmpty();
        SourceRecord sourceRecord = existingRecord
                .map(record -> {
                    record.refreshSnapshot(
                            snapshot.sourceStatus(), effectiveLastSeenAt, snapshot.rawPayload(), now);
                    return record;
                })
                .orElseGet(() -> new SourceRecord(
                        persistedMachine,
                        snapshot.sourceKey(),
                        snapshot.sourceStatus(),
                        effectiveLastSeenAt,
                        snapshot.rawPayload(),
                        now));
        sourceRecord = sourceRecordRepository.save(sourceRecord);

        List<SourceRecord> allRecords = filterActivityRecords(
                sourceRecordRepository.findByMachineId(persistedMachine.getId()),
                snapshot.sourceKey(),
                effectivePolicy.contributeToInactivity());
        Instant consolidatedLastSeenAt =
                inactivityClassificationService.resolveLatestSeenAt(allRecords, persistedMachine.getLastSeenAt());
        InactivityBand consolidatedBand = inactivityClassificationService.classify(consolidatedLastSeenAt);
        persistedMachine.updateActivity(consolidatedBand, consolidatedLastSeenAt, now);
        Machine updatedMachine = machineRepository.save(persistedMachine);

        return new ReconciliationResult(updatedMachine, sourceRecord, machineCreated, sourceRecordCreated);
    }

    /** Remove registros obsoletos de uma fonte nativa que não apareceram na coleta atual. */
    @Transactional
    public int pruneStaleSourceRecords(SourceType sourceType, Set<Long> seenMachineIds) {
        Objects.requireNonNull(sourceType, "sourceType must not be null");
        return pruneStaleSourceRecords(sourceType.name(), seenMachineIds);
    }

    /**
     * Remove registros obsoletos de uma fonte (nativa ou customizada) que não apareceram na coleta atual.
     * Por segurança (anti-wipeout), não remove registros quando {@code seenMachineIds} estiver vazio.
     */
    @Transactional
    public int pruneStaleSourceRecords(String sourceKey, Set<Long> seenMachineIds) {
        Objects.requireNonNull(sourceKey, "sourceKey must not be null");
        if (seenMachineIds == null || seenMachineIds.isEmpty()) {
            LOGGER.warn(
                    "Skipping prune for source {} because no machines were reconciled in this sync run",
                    sourceKey);
            return 0;
        }

        List<SourceRecord> existingRecords = findRecordsBySource(sourceKey);
        List<SourceRecord> staleRecords = new ArrayList<>();
        Map<Long, Machine> affectedMachines = new LinkedHashMap<>();

        for (SourceRecord record : existingRecords) {
            Machine machine = record.getMachine();
            if (machine != null && machine.getId() != null && !seenMachineIds.contains(machine.getId())) {
                staleRecords.add(record);
                affectedMachines.putIfAbsent(machine.getId(), machine);
            }
        }

        if (staleRecords.isEmpty()) {
            return 0;
        }

        sourceRecordRepository.deleteAll(staleRecords);
        sourceRecordRepository.flush();

        Instant now = clock.instant();
        for (Machine machine : affectedMachines.values()) {
            List<SourceRecord> remaining = sourceRecordRepository.findByMachineId(machine.getId());
            if (remaining.isEmpty()) {
                machineRepository.delete(machine);
            } else {
                List<SourceRecord> activityRecords = filterActivityRecords(remaining, null, true);
                Instant latestSeen = inactivityClassificationService.resolveLatestSeenAt(
                        activityRecords, machine.getFirstSeenAt());
                InactivityBand band = inactivityClassificationService.classify(latestSeen);
                machine.updateActivity(band, latestSeen, now);
                machineRepository.save(machine);
            }
        }

        LOGGER.info("Pruned {} stale {} source record(s) across {} machine(s)",
                staleRecords.size(), sourceKey, affectedMachines.size());
        return staleRecords.size();
    }

    /** Remove o registro de uma fonte nativa específica para uma máquina. */
    @Transactional
    public boolean removeSourceRecord(Long machineId, SourceType sourceType) {
        Objects.requireNonNull(sourceType, "sourceType must not be null");
        return removeSourceRecord(machineId, sourceType.name());
    }

    /** Remove o registro de uma fonte (nativa ou customizada) para uma máquina. */
    @Transactional
    public boolean removeSourceRecord(Long machineId, String sourceKey) {
        Objects.requireNonNull(machineId, "machineId must not be null");
        Objects.requireNonNull(sourceKey, "sourceKey must not be null");

        Optional<SourceRecord> existingRecord = findRecord(machineId, sourceKey);
        boolean deleted = existingRecord.isPresent();
        if (deleted) {
            sourceRecordRepository.delete(existingRecord.get());
            sourceRecordRepository.flush();
        }

        List<SourceRecord> remaining = sourceRecordRepository.findByMachineId(machineId);
        if (remaining.isEmpty()) {
            Optional<Machine> machineOpt = machineRepository.findById(machineId);
            if (machineOpt.isPresent()) {
                machineRepository.delete(machineOpt.get());
                LOGGER.info("Deleted machine {} ({}) because no source records remain after removing {}",
                        machineId, machineOpt.get().getHostname(), sourceKey);
                return true;
            }
            return false;
        }

        if (deleted) {
            machineRepository.findById(machineId).ifPresent(machine -> {
                List<SourceRecord> activityRecords = filterActivityRecords(remaining, null, true);
                Instant latestSeen = inactivityClassificationService.resolveLatestSeenAt(
                        activityRecords, machine.getFirstSeenAt());
                InactivityBand band = inactivityClassificationService.classify(latestSeen);
                machine.updateActivity(band, latestSeen, clock.instant());
                machineRepository.save(machine);
            });
        }
        return false;
    }

    /** Remove todas as máquinas órfãs que não possuem nenhum {@link SourceRecord} associado. */
    @Transactional
    public int cleanupOrphanMachines() {
        List<Machine> allMachines = machineRepository.findAll();
        List<Machine> orphans = new ArrayList<>();
        for (Machine machine : allMachines) {
            if (machine.getId() != null && sourceRecordRepository.findByMachineId(machine.getId()).isEmpty()) {
                orphans.add(machine);
            }
        }
        if (orphans.isEmpty()) {
            return 0;
        }
        machineRepository.deleteAll(orphans);
        LOGGER.info("Deleted {} orphan machine(s) with no remaining source records", orphans.size());
        return orphans.size();
    }

    private List<SourceRecord> filterActivityRecords(
            List<SourceRecord> records, String currentSourceKey, boolean currentContributes) {
        if (records == null || records.isEmpty()) {
            return List.of();
        }
        Set<String> excludedKeys = customConnectorConfigRepository == null
                ? Set.of()
                : customConnectorConfigRepository.findAll().stream()
                        .filter(cfg -> !cfg.isContributeToInactivity())
                        .map(CustomConnectorConfig::getSourceKey)
                        .collect(Collectors.toSet());
        return records.stream()
                .filter(record -> {
                    if (currentSourceKey != null && currentSourceKey.equals(record.getSourceKey()) && !currentContributes) {
                        return false;
                    }
                    return !excludedKeys.contains(record.getSourceKey());
                })
                .toList();
    }

    private Machine createNewMachine(AssetSnapshot snapshot, Instant effectiveLastSeenAt, Instant now) {
        String canonicalKey = machineMatcher.resolveCanonicalKey(snapshot);
        String hostname = snapshot.normalizedHostname() != null ? snapshot.normalizedHostname() : canonicalKey;
        InactivityBand initialBand = inactivityClassificationService.classify(effectiveLastSeenAt);
        Machine machine = new Machine(canonicalKey, hostname, initialBand, effectiveLastSeenAt);
        machine.updateSecondaryIdentifiers(snapshot.fqdn(), snapshot.serialNumber(), snapshot.macAddress(), now);
        return machine;
    }

    private Machine updateExistingMachine(
            Machine machine, AssetSnapshot snapshot, Instant effectiveLastSeenAt, Instant now) {
        String mergedSerial = snapshot.serialNumber() != null ? snapshot.serialNumber() : machine.getSerialNumber();
        String mergedMac = snapshot.macAddress() != null ? snapshot.macAddress() : machine.getMacAddress();

        if (snapshot.sourceType() == SourceType.AD) {
            machine.updatePrimaryIdentity(snapshot.normalizedHostname(), snapshot.fqdn(), now);
            machine.updateSecondaryIdentifiers(machine.getFqdn(), mergedSerial, mergedMac, now);
        } else {
            boolean hasAdRecord = machine.getId() != null
                    && sourceRecordRepository.findByMachineIdAndSourceType(machine.getId(), SourceType.AD).isPresent();
            String mergedFqdn = hasAdRecord
                    ? machine.getFqdn()
                    : (snapshot.fqdn() != null ? snapshot.fqdn() : machine.getFqdn());
            machine.updateSecondaryIdentifiers(mergedFqdn, mergedSerial, mergedMac, now);
        }
        if (effectiveLastSeenAt.isAfter(machine.getLastSeenAt())) {
            machine.updateActivity(machine.getInactivityBand(), effectiveLastSeenAt, now);
        }
        return machine;
    }

    private Optional<SourceRecord> findRecord(Long machineId, String sourceKey) {
        SourceType nativeType = SourceType.fromKeyOrNull(sourceKey);
        return nativeType != null
                ? sourceRecordRepository.findByMachineIdAndSourceType(machineId, nativeType)
                : sourceRecordRepository.findByMachineIdAndSourceKey(machineId, sourceKey);
    }

    private List<SourceRecord> findRecordsBySource(String sourceKey) {
        SourceType nativeType = SourceType.fromKeyOrNull(sourceKey);
        return nativeType != null
                ? sourceRecordRepository.findBySourceType(nativeType)
                : sourceRecordRepository.findBySourceKey(sourceKey);
    }
}
