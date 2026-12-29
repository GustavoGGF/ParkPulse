package com.parkpulse.service;

import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncRun;
import com.parkpulse.domain.SyncStatus;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** Resumo imutável de uma execução de sincronização para exibição no dashboard. */
public record SyncRunSummary(
        String sourceKey,
        SourceType sourceType,
        SyncStatus status,
        Instant startedAt,
        Instant finishedAt,
        int processedCount,
        int errorCount,
        String errorSummary) {

    private static final ZoneId DISPLAY_ZONE = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter DISPLAY_FORMATTER =
            DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(DISPLAY_ZONE);

    /** Construtor de compatibilidade baseado em {@link SourceType}. */
    public SyncRunSummary(
            SourceType sourceType,
            SyncStatus status,
            Instant startedAt,
            Instant finishedAt,
            int processedCount,
            int errorCount,
            String errorSummary) {
        this(
                sourceType != null ? sourceType.name() : null,
                sourceType,
                status,
                startedAt,
                finishedAt,
                processedCount,
                errorCount,
                errorSummary);
    }

    /** Cria um resumo a partir da entidade {@link SyncRun}. */
    public static SyncRunSummary from(SyncRun syncRun) {
        return new SyncRunSummary(
                syncRun.getSourceKey(),
                syncRun.getSourceType(),
                syncRun.getStatus(),
                syncRun.getStartedAt(),
                syncRun.getFinishedAt(),
                syncRun.getProcessedCount(),
                syncRun.getErrorCount(),
                syncRun.getErrorSummary());
    }

    /** Retorna o rótulo amigável da fonte sincronizada. */
    public String sourceLabel() {
        return sourceKey != null && !sourceKey.isBlank() ? sourceKey : "Todas as fontes";
    }

    /** Retorna o horário de início formatado para exibição. */
    public String formattedStartedAt() {
        return startedAt != null ? DISPLAY_FORMATTER.format(startedAt) : "-";
    }

    /** Retorna o horário de término formatado para exibição. */
    public String formattedFinishedAt() {
        return finishedAt != null ? DISPLAY_FORMATTER.format(finishedAt) : "Em andamento";
    }
}
