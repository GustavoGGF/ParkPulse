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

/** Histórico de execução das coletas e reconciliações por fonte. */
@Entity
@Table(name = "sync_runs")
public class SyncRun {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", length = 32)
    private SourceType sourceType;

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

    /** Inicia uma nova execução de sincronização com status em andamento. */
    public SyncRun(SourceType sourceType, Instant startedAt) {
        this.sourceType = sourceType;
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

    public SourceType getSourceType() {
        return sourceType;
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
