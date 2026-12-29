package com.parkpulse.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Locale;

/** Histórico de execução das coletas e reconciliações por fonte. */
@Entity
@Table(name = "sync_runs")
public class SyncRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "source_type", length = 64)
    private String sourceKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private SyncStatus status;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;

    @Column(name = "processed_count", nullable = false)
    private int processedCount;

    @Column(name = "error_count", nullable = false)
    private int errorCount;

    @Column(name = "error_summary", columnDefinition = "TEXT")
    private String errorSummary;

    protected SyncRun() {
    }

    /** Inicia uma nova execução de sincronização para uma fonte nativa com status em andamento. */
    public SyncRun(SourceType sourceType, Instant startedAt) {
        this(sourceType != null ? sourceType.name() : null, startedAt);
    }

    /** Inicia uma nova execução de sincronização para uma chave de fonte dinâmica. */
    public SyncRun(String sourceKey, Instant startedAt) {
        this.sourceKey = (sourceKey == null || sourceKey.isBlank())
                ? null
                : sourceKey.trim().toUpperCase(Locale.ROOT);
        this.status = SyncStatus.RUNNING;
        this.startedAt = startedAt;
        this.processedCount = 0;
        this.errorCount = 0;
    }

    /** Finaliza a execução registrando status final, contadores e resumo de erros. */
    public void finish(
            SyncStatus finalStatus,
            int processedCount,
            int errorCount,
            String errorSummary,
            Instant finishedAt) {
        this.status = finalStatus;
        this.processedCount = processedCount;
        this.errorCount = errorCount;
        this.errorSummary = errorSummary;
        this.finishedAt = finishedAt;
    }

    public Long getId() {
        return id;
    }

    /** Retorna a chave textual da fonte (nativa ou customizada). */
    public String getSourceKey() {
        return sourceKey;
    }

    /** Retorna o {@link SourceType} nativo correspondente, ou {@code null} se for fonte customizada. */
    public SourceType getSourceType() {
        return SourceType.fromKeyOrNull(sourceKey);
    }

    public SyncStatus getStatus() {
        return status;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getFinishedAt() {
        return finishedAt;
    }

    public int getProcessedCount() {
        return processedCount;
    }

    public int getErrorCount() {
        return errorCount;
    }

    public String getErrorSummary() {
        return errorSummary;
    }
}
