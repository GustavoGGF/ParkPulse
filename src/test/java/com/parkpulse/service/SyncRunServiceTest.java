package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncRun;
import com.parkpulse.domain.SyncStatus;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.repository.SyncRunRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class SyncRunServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T15:00:00Z");

    @Mock
    private SyncRunRepository syncRunRepository;

    @Mock
    private ReconciliationService reconciliationService;

    private SyncRunService service;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new SyncRunService(syncRunRepository, reconciliationService, fixedClock);
    }

    @Test
    void shouldStartAndFinishRunWithCalculatedStatuses() {
        SyncRun running = new SyncRun(SourceType.AD, NOW);
        when(syncRunRepository.save(any(SyncRun.class))).thenAnswer(inv -> inv.getArgument(0));
        when(syncRunRepository.findById(1L)).thenReturn(Optional.of(running));
        when(syncRunRepository.findById(99L)).thenReturn(Optional.empty());

        SyncRun started = service.startRun(SourceType.AD);
        assertThat(started.getStatus()).isEqualTo(SyncStatus.RUNNING);
        assertThat(started.getStartedAt()).isEqualTo(NOW);

        SyncRun success = service.finishRun(1L, 10, 0, null);
        assertThat(success.getStatus()).isEqualTo(SyncStatus.SUCCESS);
        assertThat(success.getProcessedCount()).isEqualTo(10);
        assertThat(success.getErrorCount()).isZero();
        assertThat(success.getFinishedAt()).isEqualTo(NOW);

        SyncRun partial = service.finishRun(1L, 8, 2, "2 errors");
        assertThat(partial.getStatus()).isEqualTo(SyncStatus.PARTIAL_FAILURE);

        SyncRun failed = service.finishRun(1L, 0, 3, "all failed");
        assertThat(failed.getStatus()).isEqualTo(SyncStatus.FAILED);

        assertThatThrownBy(() -> service.finishRun(99L, 0, 0, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldExecuteBatchWithPartialFailureIsolation() {
        AssetSnapshot okSnap = AssetSnapshot.of(
                SourceType.GLPI, "PC-01", null, null, null, null, null, NOW, "{}");
        AssetSnapshot badSnap = AssetSnapshot.of(
                SourceType.GLPI, null, null, null, null, null, null, NOW, "{}");

        SyncRun savedRun = new SyncRun(SourceType.GLPI, NOW);
        when(syncRunRepository.save(any(SyncRun.class))).thenReturn(savedRun);
        when(reconciliationService.reconcile(okSnap)).thenReturn(mock(ReconciliationResult.class));
        when(reconciliationService.reconcile(badSnap)).thenThrow(new IllegalArgumentException("missing id"));

        SyncRun result = service.executeBatch(SourceType.GLPI, List.of(okSnap, badSnap));

        assertThat(result.getStatus()).isEqualTo(SyncStatus.PARTIAL_FAILURE);
        assertThat(result.getProcessedCount()).isEqualTo(1);
        assertThat(result.getErrorCount()).isEqualTo(1);
        assertThat(result.getErrorSummary()).contains("missing id");
    }

    @Test
    void shouldExecuteEmptyAndAllFailedBatches() {
        SyncRun savedRun = new SyncRun(SourceType.DNS, NOW);
        when(syncRunRepository.save(any(SyncRun.class))).thenReturn(savedRun);

        SyncRun emptyResult = service.executeBatch(SourceType.DNS, List.of());
        assertThat(emptyResult.getStatus()).isEqualTo(SyncStatus.SUCCESS);
        assertThat(emptyResult.getProcessedCount()).isZero();
        assertThat(emptyResult.getErrorCount()).isZero();
        assertThat(emptyResult.getErrorSummary()).isNull();

        AssetSnapshot badSnap = AssetSnapshot.of(
                SourceType.DNS, null, null, null, null, null, null, NOW, "{}");
        when(reconciliationService.reconcile(badSnap)).thenThrow(new IllegalStateException("boom"));

        SyncRun failedResult = service.executeBatch(SourceType.DNS, List.of(badSnap));
        assertThat(failedResult.getStatus()).isEqualTo(SyncStatus.FAILED);
        assertThat(failedResult.getProcessedCount()).isZero();
        assertThat(failedResult.getErrorCount()).isEqualTo(1);
    }

    @Test
    void shouldFindRecentRunsMappedToSummaries() {
        SyncRun completed = new SyncRun(SourceType.AD, NOW.minusSeconds(60));
        completed.finish(SyncStatus.PARTIAL_FAILURE, 10, 2, "timeout", NOW);
        when(syncRunRepository.findTop10ByOrderByStartedAtDesc()).thenReturn(List.of(completed));

        List<SyncRunSummary> summaries = service.findRecentRuns();

        assertThat(summaries).hasSize(1);
        assertThat(summaries.get(0).sourceType()).isEqualTo(SourceType.AD);
        assertThat(summaries.get(0).status()).isEqualTo(SyncStatus.PARTIAL_FAILURE);
        assertThat(summaries.get(0).processedCount()).isEqualTo(10);
        assertThat(summaries.get(0).errorCount()).isEqualTo(2);
        assertThat(summaries.get(0).errorSummary()).isEqualTo("timeout");
    }

    @Test
    void shouldReturnEmptyListWhenNoRecentRunsExist() {
        when(syncRunRepository.findTop10ByOrderByStartedAtDesc()).thenReturn(List.of());

        assertThat(service.findRecentRuns()).isEmpty();
    }

    @Test
    void shouldStartRunsInBatchAndReusePreCreatedRunIds() {
        long[] nextId = {10L};
        when(syncRunRepository.save(any(SyncRun.class))).thenAnswer(inv -> {
            SyncRun run = inv.getArgument(0);
            ReflectionTestUtils.setField(run, "id", nextId[0]++);
            return run;
        });

        Map<SourceType, Long> runIds = service.startRuns(List.of(SourceType.AD, SourceType.GLPI, SourceType.AD));
        assertThat(runIds).containsEntry(SourceType.AD, 10L).containsEntry(SourceType.GLPI, 11L).hasSize(2);

        assertThat(service.resolveOrStartRunId(SourceType.AD, runIds)).isEqualTo(10L);
        assertThat(service.resolveOrStartRunId(SourceType.DNS, runIds)).isEqualTo(12L);
        assertThat(service.startRuns(List.of())).isEmpty();
        assertThat(service.startRuns(null)).isEmpty();
    }
}