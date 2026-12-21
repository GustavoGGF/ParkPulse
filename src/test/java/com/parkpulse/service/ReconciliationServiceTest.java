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
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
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
}