package com.parkpulse.service;

import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncRun;
import com.parkpulse.domain.SyncStatus;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.repository.SyncRunRepository;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serviço responsável por gerenciar o ciclo de vida das execuções de sincronização. */
@Service
public class SyncRunService {

    private final SyncRunRepository syncRunRepository;
    private final ReconciliationService reconciliationService;
    private final Clock clock;

    public SyncRunService(
            SyncRunRepository syncRunRepository,
            ReconciliationService reconciliationService,
            Clock clock) {
        this.syncRunRepository = syncRunRepository;
        this.reconciliationService = reconciliationService;
        this.clock = clock;
    }

    /** Lista as 10 execuções de sincronização mais recentes convertidas para resumo de tela. */
    @Transactional(readOnly = true)
    public List<SyncRunSummary> findRecentRuns() {
        return syncRunRepository.findTop10ByOrderByStartedAtDesc().stream()
                .map(SyncRunSummary::from)
                .toList();
    }

    /** Inicia uma nova execução de sincronização com status {@code RUNNING}. */
    @Transactional
    public SyncRun startRun(SourceType sourceType) {
        return syncRunRepository.save(new SyncRun(sourceType, clock.instant()));
    }

    /** Inicia em lote execuções {@code RUNNING} para os conectores ativos informados, preservando a ordem. */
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

    /** Reaproveita o identificador de {@code SyncRun} pré-criado ou inicia uma nova execução como fallback. */
    @Transactional
    public Long resolveOrStartRunId(SourceType sourceType, Map<SourceType, Long> preCreatedRunIds) {
        if (preCreatedRunIds != null) {
            Long existingId = preCreatedRunIds.get(sourceType);
            if (existingId != null) {
                return existingId;
            }
        }
        SyncRun run = startRun(sourceType);
        return run != null ? run.getId() : null;
    }

    /** Finaliza uma execução existente calculando o status final com base nos contadores. */
    @Transactional
    public SyncRun finishRun(Long syncRunId, int processedCount, int errorCount, String errorSummary) {
        SyncRun syncRun = syncRunRepository.findById(syncRunId)
                .orElseThrow(() -> new IllegalArgumentException("SyncRun not found: " + syncRunId));
        SyncStatus finalStatus = resolveFinalStatus(processedCount, errorCount);
        syncRun.finish(finalStatus, processedCount, errorCount, errorSummary, clock.instant());
        return syncRunRepository.save(syncRun);
    }

    /** Executa a reconciliação em lote isolando falhas por snapshot e registrando o {@link SyncRun}. */
    public SyncRun executeBatch(SourceType sourceType, Collection<AssetSnapshot> snapshots) {
        SyncRun syncRun = syncRunRepository.save(new SyncRun(sourceType, clock.instant()));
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
        syncRun.finish(resolveFinalStatus(processedCount, errorCount), processedCount, errorCount, summary, clock.instant());
        return syncRunRepository.save(syncRun);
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