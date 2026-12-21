package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.parkpulse.config.InactivityProperties;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.repository.SourceRecordRepository;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ReconciliationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T15:00:00Z");

    @Mock
    private MachineRepository machineRepository;

    @Mock
    private SourceRecordRepository sourceRecordRepository;

    @Mock
    private MachineMatcher machineMatcher;

    private ReconciliationService service;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(NOW, ZoneOffset.UTC);
        InactivityClassificationService classificationService =
                new InactivityClassificationService(new InactivityProperties(30, 60, 90), fixedClock);
        service = new ReconciliationService(
                machineRepository, sourceRecordRepository, machineMatcher, classificationService, fixedClock);
    }

    @Test
    void shouldCreateNewMachineAndSourceRecordWhenNotFound() {
        Instant seenAt = Instant.parse("2026-12-17T14:00:00Z");
        AssetSnapshot snapshot = AssetSnapshot.of(
                SourceType.AD, "pc-fin-01.corp.local", "pc-fin-01.corp.local", "SN-100",
                "00:11:22:33:44:55", "Windows 11", "ACTIVE", seenAt, "{\"ad\":true}");

        when(machineMatcher.findMatch(snapshot)).thenReturn(Optional.empty());
        when(machineMatcher.resolveCanonicalKey(snapshot)).thenReturn("PC-FIN-01");
        when(machineRepository.save(any(Machine.class))).thenAnswer(inv -> inv.getArgument(0));
        when(sourceRecordRepository.findByMachineIdAndSourceType(any(), any())).thenReturn(Optional.empty());
        when(sourceRecordRepository.save(any(SourceRecord.class))).thenAnswer(inv -> inv.getArgument(0));

        ReconciliationResult result = service.reconcile(snapshot);

        assertThat(result.machineCreated()).isTrue();
        assertThat(result.sourceRecordCreated()).isTrue();
        assertThat(result.machine().getCanonicalKey()).isEqualTo("PC-FIN-01");
        assertThat(result.machine().getHostname()).isEqualTo("PC-FIN-01");
        assertThat(result.machine().getInactivityBand()).isEqualTo(InactivityBand.ACTIVE);
        assertThat(result.machine().getFirstSeenAt()).isEqualTo(seenAt);
        assertThat(result.machine().getLastSeenAt()).isEqualTo(seenAt);
        assertThat(result.machine().getFqdn()).isEqualTo("pc-fin-01.corp.local");
        assertThat(result.machine().getSerialNumber()).isEqualTo("SN-100");
        assertThat(result.machine().getMacAddress()).isEqualTo("00:11:22:33:44:55");
        assertThat(result.sourceRecord().getSourceType()).isEqualTo(SourceType.AD);
        assertThat(result.sourceRecord().getRawPayload()).isEqualTo("{\"ad\":true}");
    }

    @Test
    void shouldUpdateExistingMachineIdempotentlyAndPreserveFirstSeenAt() {
        Instant firstSeen = Instant.parse("2026-12-01T10:00:00Z");
        Instant newerSeen = Instant.parse("2026-12-17T14:30:00Z");
        Machine existing = new Machine("PC-FIN-01", "PC-FIN-01", InactivityBand.WARNING, firstSeen);
        existing.updateSecondaryIdentifiers("pc-fin-01.corp.local", "SN-100", "00:11:22:33:44:55", firstSeen);

        SourceRecord existingRecord = new SourceRecord(
                existing, SourceType.AD, "ACTIVE", firstSeen, "{\"old\":true}", firstSeen);

        AssetSnapshot snapshot = AssetSnapshot.of(
                SourceType.AD, "PC-FIN-01", null, null, null,
                null, "ACTIVE", newerSeen, "{\"new\":true}");

        when(machineMatcher.findMatch(snapshot)).thenReturn(Optional.of(existing));
        when(machineRepository.save(existing)).thenReturn(existing);
        when(sourceRecordRepository.findByMachineIdAndSourceType(existing.getId(), SourceType.AD))
                .thenReturn(Optional.of(existingRecord));
        when(sourceRecordRepository.save(existingRecord)).thenReturn(existingRecord);
        when(sourceRecordRepository.findByMachineId(existing.getId())).thenReturn(List.of(existingRecord));

        ReconciliationResult result = service.reconcile(snapshot);

        assertThat(result.machineCreated()).isFalse();
        assertThat(result.sourceRecordCreated()).isFalse();
        assertThat(existing.getFirstSeenAt()).isEqualTo(firstSeen);
        assertThat(existing.getLastSeenAt()).isEqualTo(newerSeen);
        assertThat(existing.getInactivityBand()).isEqualTo(InactivityBand.ACTIVE);
        assertThat(existing.getFqdn()).isEqualTo("pc-fin-01.corp.local");
        assertThat(existing.getSerialNumber()).isEqualTo("SN-100");
        assertThat(existing.getMacAddress()).isEqualTo("00:11:22:33:44:55");
        assertThat(existingRecord.getRawPayload()).isEqualTo("{\"new\":true}");
        verify(machineRepository, times(2)).save(existing);
        verify(sourceRecordRepository).save(existingRecord);
    }

    @Test
    void shouldNotRegressLastSeenAtWhenSnapshotIsOlder() {
        Instant currentLastSeen = Instant.parse("2026-12-17T14:00:00Z");
        Instant olderSeen = Instant.parse("2026-12-10T10:00:00Z");
        Machine existing = new Machine("PC-01", "PC-01", InactivityBand.ACTIVE, currentLastSeen);

        AssetSnapshot snapshot = AssetSnapshot.of(
                SourceType.GLPI, "PC-01", null, "SN-NEW", null,
                null, "ACTIVE", olderSeen, "{}");

        when(machineMatcher.findMatch(snapshot)).thenReturn(Optional.of(existing));
        when(machineRepository.save(existing)).thenReturn(existing);
        when(sourceRecordRepository.findByMachineIdAndSourceType(existing.getId(), SourceType.GLPI))
                .thenReturn(Optional.empty());
        when(sourceRecordRepository.save(any(SourceRecord.class))).thenAnswer(inv -> inv.getArgument(0));

        ReconciliationResult result = service.reconcile(snapshot);

        assertThat(result.machine().getLastSeenAt()).isEqualTo(currentLastSeen);
        assertThat(result.machine().getSerialNumber()).isEqualTo("SN-NEW");
        assertThat(result.sourceRecordCreated()).isTrue();
    }

    @Test
    void shouldLetAdOverwritePrimaryIdentityFromSecondaryConnector() {
        Instant initialSeen = Instant.parse("2026-12-01T10:00:00Z");
        Instant adSeen = Instant.parse("2026-12-17T14:00:00Z");
        Machine existing = new Machine("SN-100", "OLD-GLPI-NAME", InactivityBand.WARNING, initialSeen);
        existing.updateSecondaryIdentifiers("old-glpi.local", "SN-100", "00:11:22:33:44:55", initialSeen);

        AssetSnapshot adSnapshot = AssetSnapshot.of(
                SourceType.AD, "pc-ad-01.corp.local", "pc-ad-01.corp.local", null, null,
                "Windows 11", "ACTIVE", adSeen, "{}");

        when(machineMatcher.findMatch(adSnapshot)).thenReturn(Optional.of(existing));
        when(machineRepository.save(existing)).thenReturn(existing);
        when(sourceRecordRepository.findByMachineIdAndSourceType(existing.getId(), SourceType.AD))
                .thenReturn(Optional.empty());
        when(sourceRecordRepository.save(any(SourceRecord.class))).thenAnswer(inv -> inv.getArgument(0));

        service.reconcile(adSnapshot);

        assertThat(existing.getHostname()).isEqualTo("PC-AD-01");
        assertThat(existing.getFqdn()).isEqualTo("pc-ad-01.corp.local");
        assertThat(existing.getSerialNumber()).isEqualTo("SN-100");
        assertThat(existing.getMacAddress()).isEqualTo("00:11:22:33:44:55");
    }

    @Test
    void shouldSkipPruneWhenSeenMachineIdsIsEmptyOrNull() {
        assertThat(service.pruneStaleSourceRecords(SourceType.AD, Set.of())).isZero();
        assertThat(service.pruneStaleSourceRecords(SourceType.AD, null)).isZero();
    }

    @Test
    void shouldPruneStaleAdRecordAndRecalculateRemainingSourcesOrDeleteOrphanMachine() {
        Instant oldSeen = NOW.minus(45, ChronoUnit.DAYS);
        Machine kept = machineWithId(1L, "PC-KEEP");
        Machine withDnsOnly = machineWithId(2L, "PC-DNS-ONLY");
        Machine adOnly = machineWithId(3L, "PC-AD-ONLY");

        SourceRecord keptAd = new SourceRecord(kept, SourceType.AD, "ACTIVE", NOW, "{}", NOW);
        SourceRecord staleAdWithDns = new SourceRecord(withDnsOnly, SourceType.AD, "ACTIVE", NOW, "{}", NOW);
        SourceRecord remainingDns = new SourceRecord(withDnsOnly, SourceType.DNS, "ACTIVE", oldSeen, "{}", oldSeen);
        SourceRecord staleAdOnly = new SourceRecord(adOnly, SourceType.AD, "ACTIVE", NOW, "{}", NOW);

        when(sourceRecordRepository.findBySourceType(SourceType.AD))
                .thenReturn(List.of(keptAd, staleAdWithDns, staleAdOnly));
        when(sourceRecordRepository.findByMachineId(2L)).thenReturn(List.of(remainingDns));
        when(sourceRecordRepository.findByMachineId(3L)).thenReturn(List.of());

        int pruned = service.pruneStaleSourceRecords(SourceType.AD, Set.of(1L));

        assertThat(pruned).isEqualTo(2);
        verify(sourceRecordRepository).deleteAll(List.of(staleAdWithDns, staleAdOnly));
        verify(sourceRecordRepository).flush();
        assertThat(withDnsOnly.getLastSeenAt()).isEqualTo(oldSeen);
        assertThat(withDnsOnly.getInactivityBand()).isEqualTo(InactivityBand.WARNING);
        verify(machineRepository).save(withDnsOnly);
        verify(machineRepository).delete(adOnly);
    }

    private static Machine machineWithId(Long id, String hostname) {
        Machine machine = new Machine(hostname, hostname, InactivityBand.ACTIVE, NOW);
        try {
            Field idField = Machine.class.getDeclaredField("id");
            idField.setAccessible(true);
            idField.set(machine, id);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
        return machine;
    }

    @Test
    void shouldFallbackToClockWhenLastSeenAtIsNullAndRejectNullSnapshot() {
        AssetSnapshot snapshot = AssetSnapshot.of(
                SourceType.DNS, "PC-DNS-01", "pc-dns-01.corp.local", null, null,
                null, "RESOLVED", null, "{}");

        when(machineMatcher.findMatch(snapshot)).thenReturn(Optional.empty());
        when(machineMatcher.resolveCanonicalKey(snapshot)).thenReturn("PC-DNS-01");
        when(machineRepository.save(any(Machine.class))).thenAnswer(inv -> inv.getArgument(0));
        when(sourceRecordRepository.findByMachineIdAndSourceType(any(), any())).thenReturn(Optional.empty());
        when(sourceRecordRepository.save(any(SourceRecord.class))).thenAnswer(inv -> inv.getArgument(0));

        ReconciliationResult result = service.reconcile(snapshot);

        assertThat(result.machine().getLastSeenAt()).isEqualTo(NOW);
        assertThat(result.sourceRecord().getLastSeenAt()).isEqualTo(NOW);
        assertThatThrownBy(() -> service.reconcile(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldConsolidateInactivityBandUsingMostRecentSourceRecord() {
        Instant adOldSeen = NOW.minus(95, ChronoUnit.DAYS);
        Instant meshRecentSeen = NOW.minus(2, ChronoUnit.DAYS);
        Machine existing = new Machine("PC-02", "PC-02", InactivityBand.CRITICAL, adOldSeen);
        SourceRecord adRecord = new SourceRecord(existing, SourceType.AD, "ENABLED", adOldSeen, "{}", adOldSeen);
        SourceRecord meshRecord =
                new SourceRecord(existing, SourceType.MESHCENTRAL, "ONLINE", meshRecentSeen, "{}", meshRecentSeen);

        AssetSnapshot adSnapshot = AssetSnapshot.of(
                SourceType.AD, "PC-02", null, null, null, null, "ENABLED", adOldSeen, "{}");

        when(machineMatcher.findMatch(adSnapshot)).thenReturn(Optional.of(existing));
        when(machineRepository.save(existing)).thenReturn(existing);
        when(sourceRecordRepository.findByMachineIdAndSourceType(existing.getId(), SourceType.AD))
                .thenReturn(Optional.of(adRecord));
        when(sourceRecordRepository.save(adRecord)).thenReturn(adRecord);
        when(sourceRecordRepository.findByMachineId(existing.getId())).thenReturn(List.of(adRecord, meshRecord));

        ReconciliationResult result = service.reconcile(adSnapshot);

        assertThat(result.machine().getLastSeenAt()).isEqualTo(meshRecentSeen);
        assertThat(result.machine().getInactivityBand()).isEqualTo(InactivityBand.ACTIVE);
    }

    @Test
    void shouldDeleteMachineWhenRemoveSourceRecordLeavesNoSources() {
        Machine orphan = machineWithId(50L, "LP00-DCONT02");
        SourceRecord dnsOnly = new SourceRecord(orphan, SourceType.DNS, "NOT_FOUND", NOW, "{\"ips\":[]}", NOW);

        when(sourceRecordRepository.findByMachineIdAndSourceType(50L, SourceType.DNS))
                .thenReturn(Optional.of(dnsOnly));
        when(sourceRecordRepository.findByMachineId(50L)).thenReturn(List.of());
        when(machineRepository.findById(50L)).thenReturn(Optional.of(orphan));

        boolean deleted = service.removeSourceRecord(50L, SourceType.DNS);

        assertThat(deleted).isTrue();
        verify(sourceRecordRepository).delete(dnsOnly);
        verify(sourceRecordRepository).flush();
        verify(machineRepository).delete(orphan);
    }

    @Test
    void shouldRecalculateActivityWhenRemoveSourceRecordLeavesOtherSources() {
        Instant oldSeen = NOW.minus(45, ChronoUnit.DAYS);
        Machine machine = machineWithId(51L, "PC-MULTI");
        SourceRecord dns = new SourceRecord(machine, SourceType.DNS, "NOT_FOUND", NOW, "{\"ips\":[]}", NOW);
        SourceRecord ad = new SourceRecord(machine, SourceType.AD, "ACTIVE", oldSeen, "{}", oldSeen);

        when(sourceRecordRepository.findByMachineIdAndSourceType(51L, SourceType.DNS))
                .thenReturn(Optional.of(dns));
        when(sourceRecordRepository.findByMachineId(51L)).thenReturn(List.of(ad));
        when(machineRepository.findById(51L)).thenReturn(Optional.of(machine));

        boolean deleted = service.removeSourceRecord(51L, SourceType.DNS);

        assertThat(deleted).isFalse();
        verify(sourceRecordRepository).delete(dns);
        verify(sourceRecordRepository).flush();
        assertThat(machine.getLastSeenAt()).isEqualTo(oldSeen);
        assertThat(machine.getInactivityBand()).isEqualTo(InactivityBand.WARNING);
        verify(machineRepository).save(machine);
    }

    @Test
    void shouldCleanupOrphanMachinesAndPreserveMachinesWithSources() {
        Machine orphan = machineWithId(60L, "ORPHAN-01");
        Machine active = machineWithId(61L, "ACTIVE-01");
        SourceRecord ad = new SourceRecord(active, SourceType.AD, "ACTIVE", NOW, "{}", NOW);

        when(machineRepository.findAll()).thenReturn(List.of(orphan, active));
        when(sourceRecordRepository.findByMachineId(60L)).thenReturn(List.of());
        when(sourceRecordRepository.findByMachineId(61L)).thenReturn(List.of(ad));

        int removed = service.cleanupOrphanMachines();

        assertThat(removed).isEqualTo(1);
        verify(machineRepository).deleteAll(List.of(orphan));
    }

    @Test
    void shouldReturnZeroWhenNoOrphanMachinesExistAndFalseWhenRemoveSourceRecordMissing() {
        Machine active = machineWithId(62L, "ACTIVE-02");
        SourceRecord ad = new SourceRecord(active, SourceType.AD, "ACTIVE", NOW, "{}", NOW);

        when(machineRepository.findAll()).thenReturn(List.of(active));
        when(sourceRecordRepository.findByMachineId(62L)).thenReturn(List.of(ad));
        when(sourceRecordRepository.findByMachineIdAndSourceType(62L, SourceType.DNS))
                .thenReturn(Optional.empty());

        assertThat(service.cleanupOrphanMachines()).isZero();
        assertThat(service.removeSourceRecord(62L, SourceType.DNS)).isFalse();
    }
}