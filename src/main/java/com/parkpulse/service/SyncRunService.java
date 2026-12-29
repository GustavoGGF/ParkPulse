package com.parkpulse.service;

import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncRun;
import com.parkpulse.domain.SyncStatus;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.observability.ParkPulseBusinessMetrics;
import com.parkpulse.repository.SyncRunRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serviço responsável por gerenciar o ciclo de vida das execuções de sincronização. */
@Service
public class SyncRunService {

    private final SyncRunRepository syncRunRepository;
    private final ReconciliationService reconciliationService;
    private final Clock clock;
    private final ParkPulseBusinessMetrics businessMetrics;

    public SyncRunService(
            SyncRunRepository syncRunRepository,
            ReconciliationService reconciliationService,
            Clock clock) {
        this(syncRunRepository, reconciliationService, clock, null);
    }

    @Autowired
    public SyncRunService(
            SyncRunRepository syncRunRepository,
            ReconciliationService reconciliationService,
            Clock clock,
            ParkPulseBusinessMetrics businessMetrics) {
        this.syncRunRepository = syncRunRepository;
        this.reconciliationService = reconciliationService;
        this.clock = clock;
        this.businessMetrics = businessMetrics;
    }

    /** Lista as 10 execuções de sincronização mais recentes convertidas para resumo de tela. */
    @Transactional(readOnly = true)
    public List<SyncRunSummary> findRecentRuns() {
        return syncRunRepository.findTop10ByOrderByStartedAtDesc().stream()
                .map(SyncRunSummary::from)
                .toList();
    }

    /** Inicia uma nova execução de sincronização para uma fonte nativa. */
    @Transactional
    public SyncRun startRun(SourceType sourceType) {
        return startRun(sourceType != null ? sourceType.name() : null);
    }

    /** Inicia uma nova execução de sincronização para uma chave de fonte dinâmica. */
    @Transactional
    public SyncRun startRun(String sourceKey) {
        return syncRunRepository.save(new SyncRun(sourceKey, clock.instant()));
    }

    /** Inicia em lote execuções {@code RUNNING} para os conectores nativos informados. */
    @Transactional
    public Map<SourceType, Long> startRuns(Collection<SourceType> sourceTypes) {
        Map<SourceType, Long> runIds = new LinkedHashMap<>();
        if (sourceTypes == null || sourceTypes.isEmpty()) {
            return runIds;
        }
        for (SourceType sourceType : sourceTypes) {
            if (sourceType == null || runIds.containsKey(sourceType)) {
                continue;
            }
            SyncRun saved = syncRunRepository.save(new SyncRun(sourceType, clock.instant()));
            if (saved != null && saved.getId() != null) {
                runIds.put(sourceType, saved.getId());
            }
        }
        return runIds;
    }

    /** Inicia em lote execuções {@code RUNNING} para chaves de fonte nativas e customizadas. */
    @Transactional
    public Map<String, Long> startRunsByKeys(Collection<String> sourceKeys) {
        Map<String, Long> runIds = new LinkedHashMap<>();
        if (sourceKeys == null || sourceKeys.isEmpty()) {
            return runIds;
        }
        for (String sourceKey : sourceKeys) {
            if (sourceKey == null || sourceKey.isBlank() || runIds.containsKey(sourceKey)) {
                continue;
            }
            SyncRun saved = syncRunRepository.save(new SyncRun(sourceKey, clock.instant()));
            if (saved != null && saved.getId() != null) {
                runIds.put(sourceKey, saved.getId());
            }
        }
        return runIds;
    }

    /** Reaproveita o ID de {@code SyncRun} pré-criado para uma fonte nativa ou inicia uma nova execução. */
    @Transactional
    public Long resolveOrStartRunId(SourceType sourceType, Map<?, Long> preCreatedRunIds) {
        return resolveOrStartRunId(sourceType != null ? sourceType.name() : null, preCreatedRunIds);
    }

    /** Reaproveita o ID de {@code SyncRun} pré-criado por chave/enum ou inicia uma nova execução. */
    @Transactional
    public Long resolveOrStartRunId(String sourceKey, Map<?, Long> preCreatedRunIds) {
        if (preCreatedRunIds != null && sourceKey != null) {
            Long existingId = preCreatedRunIds.get(sourceKey);
            if (existingId != null) {
                return existingId;
            }
            SourceType nativeType = SourceType.fromKeyOrNull(sourceKey);
            if (nativeType != null) {
                existingId = preCreatedRunIds.get(nativeType);
                if (existingId != null) {
                    return existingId;
                }
            }
        }
        SyncRun run = startRun(sourceKey);
        return run != null ? run.getId() : null;
    }

    /** Finaliza uma execução existente calculando o status final com base nos contadores. */
    @Transactional
    public SyncRun finishRun(Long syncRunId, int processedCount, int errorCount, String errorSummary) {
        SyncRun syncRun = syncRunRepository.findById(syncRunId)
                .orElseThrow(() -> new IllegalArgumentException("SyncRun not found: " + syncRunId));
        SyncStatus finalStatus = resolveFinalStatus(processedCount, errorCount);
        Instant finishedAt = clock.instant();
        syncRun.finish(finalStatus, processedCount, errorCount, errorSummary, finishedAt);
        SyncRun saved = syncRunRepository.save(syncRun);
        recordMetrics(syncRun.getSourceKey(), finalStatus, syncRun.getStartedAt(), finishedAt);
        return saved;
    }

    /** Executa a reconciliação em lote para uma fonte nativa isolando falhas por snapshot. */
    public SyncRun executeBatch(SourceType sourceType, Collection<AssetSnapshot> snapshots) {
        return executeBatch(sourceType != null ? sourceType.name() : null, snapshots);
    }

    /** Executa a reconciliação em lote para uma chave de fonte dinâmica isolando falhas por snapshot. */
    public SyncRun executeBatch(String sourceKey, Collection<AssetSnapshot> snapshots) {
        Instant startedAt = clock.instant();
        SyncRun syncRun = syncRunRepository.save(new SyncRun(sourceKey, startedAt));
        int processedCount = 0;
        int errorCount = 0;
        List<String> errors = new ArrayList<>();

        for (AssetSnapshot snapshot : snapshots) {
            try {
                reconciliationService.reconcile(snapshot);
                processedCount++;
            } catch (RuntimeException ex) {
                errorCount++;
                errors.add(ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName());
            }
        }

        String summary = errors.isEmpty() ? null : String.join("; ", errors);
        SyncStatus finalStatus = resolveFinalStatus(processedCount, errorCount);
        Instant finishedAt = clock.instant();
        syncRun.finish(finalStatus, processedCount, errorCount, summary, finishedAt);
        SyncRun saved = syncRunRepository.save(syncRun);
        recordMetrics(sourceKey, finalStatus, startedAt, finishedAt);
        return saved;
    }

    private void recordMetrics(String sourceKey, SyncStatus finalStatus, Instant startedAt, Instant finishedAt) {
        if (businessMetrics == null) {
            return;
        }
        Duration duration = (startedAt != null && finishedAt != null)
                ? Duration.between(startedAt, finishedAt)
                : null;
        businessMetrics.recordSyncRun(sourceKey, finalStatus, duration);
        businessMetrics.invalidateCache();
    }

    private SyncStatus resolveFinalStatus(int processedCount, int errorCount) {
        if (errorCount == 0) {
            return SyncStatus.SUCCESS;
        }
        if (processedCount > 0) {
            return SyncStatus.PARTIAL_FAILURE;
        }
        return SyncStatus.FAILED;
    }
}
