package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncRun;
import com.parkpulse.domain.SyncStatus;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.repository.SyncRunRepository;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DashboardSummaryServiceTest {

    @Mock
    private MachineRepository machineRepository;

    @Mock
    private DivergenceDetectionService divergenceDetectionService;

    @Mock
    private SyncRunRepository syncRunRepository;

    @InjectMocks
    private DashboardSummaryService service;

    @Test
    void returnsZeroedSummaryWhenDatabaseIsEmpty() {
        for (InactivityBand band : InactivityBand.values()) {
            when(machineRepository.countByInactivityBand(band)).thenReturn(0L);
        }
        when(divergenceDetectionService.detectAll()).thenReturn(List.of());
        when(syncRunRepository.findTop10ByOrderByStartedAtDesc()).thenReturn(List.of());

        DashboardSummary summary = service.getSummary();

        assertThat(summary.totalMachines()).isZero();
        assertThat(summary.countByBand(InactivityBand.ACTIVE)).isZero();
        assertThat(summary.countByBand(InactivityBand.WARNING)).isZero();
        assertThat(summary.countByBand(InactivityBand.INACTIVE)).isZero();
        assertThat(summary.countByBand(InactivityBand.CRITICAL)).isZero();
        assertThat(summary.totalDivergentMachines()).isZero();
        assertThat(summary.totalDivergences()).isZero();
        for (DivergenceType type : DivergenceType.values()) {
            assertThat(summary.countByDivergenceType(type)).isZero();
        }
        assertThat(summary.lastSyncRun()).isEmpty();
    }

    @Test
    void aggregatesBandCountsDivergencesAndLatestSyncRun() {
        when(machineRepository.countByInactivityBand(InactivityBand.ACTIVE)).thenReturn(10L);
        when(machineRepository.countByInactivityBand(InactivityBand.WARNING)).thenReturn(3L);
        when(machineRepository.countByInactivityBand(InactivityBand.INACTIVE)).thenReturn(2L);
        when(machineRepository.countByInactivityBand(InactivityBand.CRITICAL)).thenReturn(1L);

        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        Machine m1 = new Machine("PC-01", "PC-01", InactivityBand.ACTIVE, now);
        Machine m2 = new Machine("PC-02", "PC-02", InactivityBand.WARNING, now);
        Machine m3 = new Machine("PC-03", "PC-03", InactivityBand.CRITICAL, now);

        when(divergenceDetectionService.detectAll()).thenReturn(List.of(
                new MachineDivergence(m1, Set.of(SourceType.AD), Set.of()),
                new MachineDivergence(m2, Set.of(SourceType.AD),
                        Set.of(DivergenceType.IN_AD_MISSING_GLPI, DivergenceType.MISSING_MESHCENTRAL_AGENT)),
                new MachineDivergence(m3, Set.of(SourceType.DNS),
                        Set.of(DivergenceType.IN_DNS_MISSING_AD, DivergenceType.MISSING_MESHCENTRAL_AGENT))));

        SyncRun latest = new SyncRun(SourceType.AD, now.minusSeconds(120));
        latest.finish(SyncStatus.SUCCESS, 16, 0, null, now);
        when(syncRunRepository.findTop10ByOrderByStartedAtDesc()).thenReturn(List.of(latest));

        DashboardSummary summary = service.getSummary();

        assertThat(summary.totalMachines()).isEqualTo(16L);
        assertThat(summary.countByBand(InactivityBand.ACTIVE)).isEqualTo(10L);
        assertThat(summary.countByBand(InactivityBand.WARNING)).isEqualTo(3L);
        assertThat(summary.countByBand(InactivityBand.INACTIVE)).isEqualTo(2L);
        assertThat(summary.countByBand(InactivityBand.CRITICAL)).isEqualTo(1L);
        assertThat(summary.totalDivergentMachines()).isEqualTo(2L);
        assertThat(summary.totalDivergences()).isEqualTo(4L);
        assertThat(summary.countByDivergenceType(DivergenceType.IN_AD_MISSING_GLPI)).isEqualTo(1L);
        assertThat(summary.countByDivergenceType(DivergenceType.IN_DNS_MISSING_AD)).isEqualTo(1L);
        assertThat(summary.countByDivergenceType(DivergenceType.MISSING_MESHCENTRAL_AGENT)).isEqualTo(2L);
        assertThat(summary.countByDivergenceType(DivergenceType.DNS_STALE)).isZero();

        assertThat(summary.lastSyncRun()).isPresent();
        SyncRunSummary run = summary.lastSyncRun().get();
        assertThat(run.sourceLabel()).isEqualTo("AD");
        assertThat(run.status()).isEqualTo(SyncStatus.SUCCESS);
        assertThat(run.processedCount()).isEqualTo(16);
        assertThat(run.errorCount()).isZero();
        assertThat(run.formattedStartedAt()).isNotEqualTo("-");
        assertThat(run.formattedFinishedAt()).isNotEqualTo("Em andamento");
    }

    @Test
    void handlesRunningSyncRunWithNullSourceType() {
        for (InactivityBand band : InactivityBand.values()) {
            when(machineRepository.countByInactivityBand(band)).thenReturn(0L);
        }
        when(divergenceDetectionService.detectAll()).thenReturn(List.of());
        SyncRun running = new SyncRun((SourceType) null, Instant.parse("2026-12-21T10:00:00Z"));
        when(syncRunRepository.findTop10ByOrderByStartedAtDesc()).thenReturn(List.of(running));

        SyncRunSummary run = service.getSummary().lastSyncRun().orElseThrow();
        assertThat(run.sourceLabel()).isEqualTo("Todas as fontes");
        assertThat(run.formattedFinishedAt()).isEqualTo("Em andamento");
    }
}
