package com.parkpulse.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.parkpulse.config.ObservabilityProperties;
import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncStatus;
import com.parkpulse.repository.SourceRecordRepository;
import com.parkpulse.service.DashboardSummary;
import com.parkpulse.service.DashboardSummaryService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Testes unitários para {@link ParkPulseBusinessMetrics}. */
class ParkPulseBusinessMetricsTest {

    private SimpleMeterRegistry meterRegistry;
    private DashboardSummaryService dashboardSummaryService;
    private SourceRecordRepository sourceRecordRepository;
    private AtomicReference<Instant> currentInstant;
    private ParkPulseBusinessMetrics metrics;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        dashboardSummaryService = mock(DashboardSummaryService.class);
        sourceRecordRepository = mock(SourceRecordRepository.class);
        currentInstant = new AtomicReference<>(Instant.parse("2026-12-28T12:00:00Z"));
        Clock clock = new MutableClock(currentInstant);

        when(dashboardSummaryService.getSummary()).thenReturn(new DashboardSummary(
                10L,
                Map.of(
                        InactivityBand.ACTIVE, 6L,
                        InactivityBand.WARNING, 2L,
                        InactivityBand.INACTIVE, 1L,
                        InactivityBand.CRITICAL, 1L),
                3L,
                4L,
                Map.of(
                        DivergenceType.IN_AD_MISSING_GLPI, 2L,
                        DivergenceType.DNS_STALE, 2L),
                Optional.empty()));
        when(sourceRecordRepository.countBySourceType(SourceType.AD)).thenReturn(10L);
        when(sourceRecordRepository.countBySourceType(SourceType.DNS)).thenReturn(8L);
        when(sourceRecordRepository.countBySourceType(SourceType.GLPI)).thenReturn(7L);
        when(sourceRecordRepository.countBySourceType(SourceType.MESHCENTRAL)).thenReturn(6L);
        when(sourceRecordRepository.countBySourceType(SourceType.ANTIVIRUS)).thenReturn(0L);

        metrics = new ParkPulseBusinessMetrics(
                meterRegistry,
                dashboardSummaryService,
                sourceRecordRepository,
                new ObservabilityProperties("", false, 30L),
                clock);
    }

    @Test
    void shouldExposeAllBusinessGaugesAndRespectCacheTtl() {
        assertThat(meterRegistry.get("parkpulse_machines_total").gauge().value()).isEqualTo(10.0);
        assertThat(meterRegistry.get("parkpulse_divergent_machines_total").gauge().value()).isEqualTo(3.0);
        assertThat(meterRegistry.get("parkpulse_machines_by_inactivity_band").tag("band", "ACTIVE").gauge().value())
                .isEqualTo(6.0);
        assertThat(meterRegistry.get("parkpulse_machines_by_inactivity_band").tag("band", "CRITICAL").gauge().value())
                .isEqualTo(1.0);
        assertThat(meterRegistry.get("parkpulse_source_records_total").tag("source", "AD").gauge().value())
                .isEqualTo(10.0);
        assertThat(meterRegistry.get("parkpulse_divergences_total").tag("type", "DNS_STALE").gauge().value())
                .isEqualTo(2.0);
        assertThat(meterRegistry.get("parkpulse_divergences_total").tag("type", "MISSING_DNS").gauge().value())
                .isEqualTo(0.0);

        verify(dashboardSummaryService, times(1)).getSummary();

        currentInstant.set(Instant.parse("2026-12-28T12:00:29Z"));
        assertThat(meterRegistry.get("parkpulse_machines_total").gauge().value()).isEqualTo(10.0);
        verify(dashboardSummaryService, times(1)).getSummary();

        currentInstant.set(Instant.parse("2026-12-28T12:00:31Z"));
        assertThat(meterRegistry.get("parkpulse_machines_total").gauge().value()).isEqualTo(10.0);
        verify(dashboardSummaryService, times(2)).getSummary();

        metrics.invalidateCache();
        assertThat(meterRegistry.get("parkpulse_machines_total").gauge().value()).isEqualTo(10.0);
        verify(dashboardSummaryService, times(3)).getSummary();
    }

    @Test
    void shouldRecordSyncRunSyncAllAndDlqMetrics() {
        metrics.recordSyncRun(SourceType.AD, SyncStatus.SUCCESS, Duration.ofSeconds(4));
        metrics.recordSyncRun((SourceType) null, null, Duration.ofMillis(-1));
        metrics.recordSyncAllDuration(Duration.ofSeconds(12));
        metrics.recordSyncAllDuration(null);
        metrics.recordDlqFailure(SourceType.GLPI);
        metrics.recordDlqFailure((SourceType) null);

        assertThat(meterRegistry.get("parkpulse_sync_runs_total")
                .tag("source", "AD").tag("status", "SUCCESS").counter().count()).isEqualTo(1.0);
        assertThat(meterRegistry.get("parkpulse_sync_duration_seconds")
                .tag("source", "AD").tag("status", "SUCCESS").timer().count()).isEqualTo(1L);
        assertThat(meterRegistry.get("parkpulse_sync_runs_total")
                .tag("source", "UNKNOWN").tag("status", "UNKNOWN").counter().count()).isEqualTo(1.0);
        assertThat(meterRegistry.get("parkpulse_sync_all_duration_seconds").timer().count()).isEqualTo(1L);
        assertThat(meterRegistry.get("parkpulse_sync_dlq_total").tag("source", "GLPI").counter().count())
                .isEqualTo(1.0);
        assertThat(meterRegistry.get("parkpulse_sync_dlq_total").tag("source", "UNKNOWN").counter().count())
                .isEqualTo(1.0);
    }

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> ref;

        private MutableClock(AtomicReference<Instant> ref) {
            this.ref = ref;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return ref.get();
        }
    }
}
