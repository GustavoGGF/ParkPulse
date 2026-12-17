package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncRun;
import com.parkpulse.domain.SyncStatus;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.repository.SourceRecordRepository;
import com.parkpulse.repository.SyncRunRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class ReconciliationIntegrationTest {

    @Autowired
    private ReconciliationService reconciliationService;

    @Autowired
    private SyncRunService syncRunService;

    @Autowired
    private MachineRepository machineRepository;

    @Autowired
    private SourceRecordRepository sourceRecordRepository;

    @Autowired
    private SyncRunRepository syncRunRepository;

    @BeforeEach
    @AfterEach
    void cleanUp() {
        sourceRecordRepository.deleteAll();
        machineRepository.deleteAll();
        syncRunRepository.deleteAll();
    }

    @Test
    void shouldReconcileAcrossSourcesIdempotentlyAndMatchBySecondaryKeys() {
        Instant t1 = Instant.parse("2026-12-01T10:00:00Z");
        Instant t2 = Instant.parse("2026-12-10T10:00:00Z");
        Instant t3 = Instant.parse("2026-12-17T10:00:00Z");

        AssetSnapshot adSnapshot = AssetSnapshot.of(
                SourceType.AD, "pc-fin-01.corp.local", "pc-fin-01.corp.local", null, null,
                "Windows 11", "ENABLED", t1, "{\"source\":\"AD\",\"v\":1}");
        ReconciliationResult first = reconciliationService.reconcile(adSnapshot);

        assertThat(first.machineCreated()).isTrue();
        assertThat(first.sourceRecordCreated()).isTrue();

        // Re-reconcile same source (idempotent)
        AssetSnapshot adSnapshotUpdated = AssetSnapshot.of(
                SourceType.AD, "PC-FIN-01", "pc-fin-01.corp.local", "SN-FIN-01", "00:11:22:33:44:55",
                "Windows 11", "ENABLED", t2, "{\"source\":\"AD\",\"v\":2}");
        ReconciliationResult second = reconciliationService.reconcile(adSnapshotUpdated);

        assertThat(second.machineCreated()).isFalse();
        assertThat(second.sourceRecordCreated()).isFalse();
        assertThat(second.machine().getId()).isEqualTo(first.machine().getId());
        assertThat(second.machine().getFirstSeenAt()).isEqualTo(t1);
        assertThat(second.machine().getLastSeenAt()).isEqualTo(t2);

        // Renamed hostname in GLPI, but matches by serialNumber
        AssetSnapshot glpiSnapshot = AssetSnapshot.of(
                SourceType.GLPI, "PC-FIN-OLD", null, "SN-FIN-01", null,
                "Windows 11", "ACTIVE", t3, "{\"source\":\"GLPI\"}");
        ReconciliationResult third = reconciliationService.reconcile(glpiSnapshot);

        assertThat(third.machineCreated()).isFalse();
        assertThat(third.sourceRecordCreated()).isTrue();
        assertThat(third.machine().getId()).isEqualTo(first.machine().getId());
        assertThat(third.machine().getLastSeenAt()).isEqualTo(t3);

        List<Machine> machines = machineRepository.findAll();
        assertThat(machines).hasSize(1);
        List<SourceRecord> records = sourceRecordRepository.findByMachineId(first.machine().getId());
        assertThat(records).hasSize(2);
    }

    @Test
    void shouldPersistSyncRunLifecycleViaExecuteBatch() {
        Instant now = Instant.parse("2026-12-17T14:00:00Z");
        AssetSnapshot valid = AssetSnapshot.of(
                SourceType.MESHCENTRAL, "PC-OPS-01", null, null, "AA:BB:CC:DD:EE:FF",
                "Ubuntu 24.04", "ONLINE", now, "{\"mesh\":true}");
        AssetSnapshot invalid = AssetSnapshot.of(
                SourceType.MESHCENTRAL, null, null, null, null,
                null, "UNKNOWN", now, "{}");

        SyncRun syncRun = syncRunService.executeBatch(SourceType.MESHCENTRAL, List.of(valid, invalid));

        assertThat(syncRun.getId()).isNotNull();
        assertThat(syncRun.getStatus()).isEqualTo(SyncStatus.PARTIAL_FAILURE);
        assertThat(syncRun.getProcessedCount()).isEqualTo(1);
        assertThat(syncRun.getErrorCount()).isEqualTo(1);
        assertThat(syncRun.getStartedAt()).isNotNull();
        assertThat(syncRun.getFinishedAt()).isNotNull();
        assertThat(machineRepository.findAll()).hasSize(1);
    }

    @Test
    void shouldUpdateInactivityBandFromCriticalToActiveWhenNewerSourceArrives() {
        Instant oldSeen = Instant.now().minus(95, ChronoUnit.DAYS);
        Instant recentSeen = Instant.now().minus(1, ChronoUnit.DAYS);

        AssetSnapshot oldAdSnapshot = AssetSnapshot.of(
                SourceType.AD, "PC-BAND-01", null, null, null, "Windows 11", "ENABLED", oldSeen, "{}");
        ReconciliationResult first = reconciliationService.reconcile(oldAdSnapshot);
        assertThat(first.machine().getInactivityBand()).isEqualTo(InactivityBand.CRITICAL);

        AssetSnapshot recentMeshSnapshot = AssetSnapshot.of(
                SourceType.MESHCENTRAL, "PC-BAND-01", null, null, null, "Windows 11", "ONLINE", recentSeen, "{}");
        ReconciliationResult second = reconciliationService.reconcile(recentMeshSnapshot);
        assertThat(second.machine().getInactivityBand()).isEqualTo(InactivityBand.ACTIVE);
        assertThat(machineRepository.findById(first.machine().getId()).orElseThrow().getInactivityBand())
                .isEqualTo(InactivityBand.ACTIVE);
    }
}