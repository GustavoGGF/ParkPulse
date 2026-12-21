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
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serviço responsável por reconciliar snapshots de ativos em máquinas e registros por fonte. */
@Service
public class ReconciliationService {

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