package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncStatus;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class SyncRunSummaryTest {

    @Test
    void shouldFormatTimestampsInAmericaSaoPauloTimezone() {
        Instant startedAt = Instant.parse("2026-12-23T13:50:00Z");
        Instant finishedAt = Instant.parse("2026-12-23T13:52:00Z");

        SyncRunSummary summary = new SyncRunSummary(
                SourceType.DNS, SyncStatus.SUCCESS, startedAt, finishedAt, 12, 0, null);

        assertThat(summary.formattedStartedAt()).isEqualTo("23/12/2026 10:50");
        assertThat(summary.formattedFinishedAt()).isEqualTo("23/12/2026 10:52");
        assertThat(summary.sourceLabel()).isEqualTo("DNS");
    }

    @Test
    void shouldHandleNullTimestampsAndSourceType() {
        SyncRunSummary summary = new SyncRunSummary(
                null, SyncStatus.RUNNING, null, null, 0, 0, null);

        assertThat(summary.formattedStartedAt()).isEqualTo("-");
        assertThat(summary.formattedFinishedAt()).isEqualTo("Em andamento");
        assertThat(summary.sourceLabel()).isEqualTo("Todas as fontes");
    }
}
