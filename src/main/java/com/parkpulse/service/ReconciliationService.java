package com.parkpulse.service;

import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.model.AssetSnapshot;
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
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    public ReconciliationService(
            MachineRepository machineRepository,
            SourceRecordRepository sourceRecordRepository,
            MachineMatcher machineMatcher,
            InactivityClassificationService inactivityClassificationService,
            Clock clock) {
        this.machineRepository = machineRepository;
        this.sourceRecordRepository = sourceRecordRepository;
        this.machineMatcher = machineMatcher;
        this.inactivityClassificationService = inactivityClassificationService;
        this.clock = clock;
    }

    /** Reconcilia um {@link AssetSnapshot} de forma idempotente atualizando máquina e fonte. */
    @Transactional
    public ReconciliationResult reconcile(AssetSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot must not be null");
        Instant now = clock.instant();
        Instant effectiveLastSeenAt = snapshot.lastSeenAt() != null ? snapshot.lastSeenAt() : now;

        Optional<Machine> existingMachine = machineMatcher.findMatch(snapshot);
        boolean machineCreated = existingMachine.isEmpty();
        Machine machine = existingMachine
                .map(found -> updateExistingMachine(found, snapshot, effectiveLastSeenAt, now))
                .orElseGet(() -> createNewMachine(snapshot, effectiveLastSeenAt, now));
        Machine persistedMachine = machineRepository.save(machine);

        Optional<SourceRecord> existingRecord =
                sourceRecordRepository.findByMachineIdAndSourceType(persistedMachine.getId(), snapshot.sourceType());
        boolean sourceRecordCreated = existingRecord.isEmpty();
        SourceRecord sourceRecord = existingRecord
                .map(record -> {
                    record.refreshSnapshot(
                            snapshot.sourceStatus(), effectiveLastSeenAt, snapshot.rawPayload(), now);
                    return record;
                })
                .orElseGet(() -> new SourceRecord(
                        persistedMachine,
                        snapshot.sourceType(),
                        snapshot.sourceStatus(),
                        effectiveLastSeenAt,
                        snapshot.rawPayload(),
                        now));
        sourceRecord = sourceRecordRepository.save(sourceRecord);

        List<SourceRecord> allRecords = sourceRecordRepository.findByMachineId(persistedMachine.getId());
        Instant consolidatedLastSeenAt =
                inactivityClassificationService.resolveLatestSeenAt(allRecords, persistedMachine.getLastSeenAt());
        InactivityBand consolidatedBand = inactivityClassificationService.classify(consolidatedLastSeenAt);
        persistedMachine.updateActivity(consolidatedBand, consolidatedLastSeenAt, now);
        Machine updatedMachine = machineRepository.save(persistedMachine);

        return new ReconciliationResult(updatedMachine, sourceRecord, machineCreated, sourceRecordCreated);
    }

    /**
     * Remove registros obsoletos de uma fonte que não apareceram na coleta completa atual.
     * Recalcula atividade das máquinas que ainda possuem outras fontes e remove máquinas sem nenhuma fonte restante.
     * Por segurança (anti-wipeout), não remove registros quando {@code seenMachineIds} estiver vazio.
     */
    @Transactional
    public int pruneStaleSourceRecords(SourceType sourceType, Set<Long> seenMachineIds) {
        Objects.requireNonNull(sourceType, "sourceType must not be null");
        if (seenMachineIds == null || seenMachineIds.isEmpty()) {
            LOGGER.warn(
                    "Skipping prune for source {} because no machines were reconciled in this sync run",
                    sourceType);
            return 0;
        }

        List<SourceRecord> existingRecords = sourceRecordRepository.findBySourceType(sourceType);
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
                Instant latestSeen = inactivityClassificationService.resolveLatestSeenAt(
                        remaining, machine.getFirstSeenAt());
                InactivityBand band = inactivityClassificationService.classify(latestSeen);
                machine.updateActivity(band, latestSeen, now);
                machineRepository.save(machine);
            }
        }

        LOGGER.info("Pruned {} stale {} source record(s) across {} machine(s)",
                staleRecords.size(), sourceType, affectedMachines.size());
        return staleRecords.size();
    }

    /**
     * Remove o registro de uma fonte específica para uma máquina.
     * Caso a máquina fique sem nenhuma fonte restante, ela é removida automaticamente.
     * Caso ainda possua outras fontes, recalcula sua atividade consolidada.
     *
     * @return {@code true} se a máquina foi removida por não possuir mais fontes; {@code false} caso contrário
     */
    @Transactional
    public boolean removeSourceRecord(Long machineId, SourceType sourceType) {
        Objects.requireNonNull(machineId, "machineId must not be null");
        Objects.requireNonNull(sourceType, "sourceType must not be null");

        Optional<SourceRecord> existingRecord =
                sourceRecordRepository.findByMachineIdAndSourceType(machineId, sourceType);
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
                        machineId, machineOpt.get().getHostname(), sourceType);
                return true;
            }
            return false;
        }

        if (deleted) {
            machineRepository.findById(machineId).ifPresent(machine -> {
                Instant latestSeen = inactivityClassificationService.resolveLatestSeenAt(
                        remaining, machine.getFirstSeenAt());
                InactivityBand band = inactivityClassificationService.classify(latestSeen);
                machine.updateActivity(band, latestSeen, clock.instant());
                machineRepository.save(machine);
            });
        }
        return false;
    }

    /**
     * Remove todas as máquinas órfãs que não possuem nenhum {@link SourceRecord} associado.
     *
     * @return quantidade de máquinas removidas
     */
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
}