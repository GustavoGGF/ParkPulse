package com.parkpulse.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class SyncRunTest {

    @Test
    void shouldStartRunningAndFinishWithCountsAndSummary() {
        Instant startedAt = Instant.parse("2026-12-17T14:00:00Z");
        SyncRun syncRun = new SyncRun(SourceType.GLPI, startedAt);

        assertThat(syncRun.getId()).isNull();
        assertThat(syncRun.getSourceType()).isEqualTo(SourceType.GLPI);
        assertThat(syncRun.getStatus()).isEqualTo(SyncStatus.RUNNING);
        assertThat(syncRun.getStartedAt()).isEqualTo(startedAt);
        assertThat(syncRun.getFinishedAt()).isNull();
        assertThat(syncRun.getProcessedCount()).isZero();
        assertThat(syncRun.getErrorCount()).isZero();
        assertThat(syncRun.getErrorSummary()).isNull();

        Instant finishedAt = Instant.parse("2026-12-17T14:02:00Z");
        syncRun.finish(SyncStatus.PARTIAL_FAILURE, 42, 2, "Timeout em 2 hosts", finishedAt);

        assertThat(syncRun.getStatus()).isEqualTo(SyncStatus.PARTIAL_FAILURE);
        assertThat(syncRun.getProcessedCount()).isEqualTo(42);
        assertThat(syncRun.getErrorCount()).isEqualTo(2);
        assertThat(syncRun.getErrorSummary()).isEqualTo("Timeout em 2 hosts");
        assertThat(syncRun.getFinishedAt()).isEqualTo(finishedAt);
    }
}
