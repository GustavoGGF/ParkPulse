package com.parkpulse.observability;

import com.parkpulse.config.ObservabilityProperties;
import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncStatus;
import com.parkpulse.repository.SourceRecordRepository;
import com.parkpulse.service.DashboardSummary;
import com.parkpulse.service.DashboardSummaryService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Registra e atualiza métricas de negócio do ParkPulse no {@link MeterRegistry} (Micrometer/Prometheus).
 * Os gauges de banco usam cache em memória com TTL configurável para reduzir carga durante scrapes frequentes.
 */
@Component
public class ParkPulseBusinessMetrics {

    private static final String UNKNOWN_SOURCE = "UNKNOWN";

    private final MeterRegistry meterRegistry;
    private final DashboardSummaryService dashboardSummaryService;
    private final SourceRecordRepository sourceRecordRepository;
    private final long cacheTtlSeconds;
    private final Clock clock;

    private volatile CachedSnapshot cachedSnapshot;

    public ParkPulseBusinessMetrics(
            MeterRegistry meterRegistry,
            DashboardSummaryService dashboardSummaryService,
            SourceRecordRepository sourceRecordRepository,
            ObservabilityProperties observabilityProperties,
            Clock clock) {
        this.meterRegistry = meterRegistry;
        this.dashboardSummaryService = dashboardSummaryService;
        this.sourceRecordRepository = sourceRecordRepository;
        this.cacheTtlSeconds = observabilityProperties.metricsCacheTtlSeconds();
        this.clock = clock;
        registerGauges();
    }

    private void registerGauges() {
        Gauge.builder("parkpulse_machines_total", this, m -> m.snapshot().totalMachines())
                .description("Total de maquinas monitoradas no ParkPulse")
                .register(meterRegistry);

        Gauge.builder("parkpulse_divergent_machines_total", this, m -> m.snapshot().totalDivergentMachines())
                .description("Total de maquinas com ao menos uma divergencia detectada")
                .register(meterRegistry);

        for (InactivityBand band : InactivityBand.values()) {
            Gauge.builder(
                            "parkpulse_machines_by_inactivity_band",
                            this,
                            m -> m.snapshot().machinesByBand().getOrDefault(band, 0L))
                    .tag("band", band.name())
                    .description("Contagem de maquinas por faixa de inatividade")
                    .register(meterRegistry);
        }

        for (SourceType source : SourceType.values()) {
            Gauge.builder(
                            "parkpulse_source_records_total",
                            this,
                            m -> m.snapshot().sourceRecordsByType().getOrDefault(source, 0L))
                    .tag("source", source.name())
                    .description("Contagem de registros coletados por fonte externa")
                    .register(meterRegistry);
        }

        for (DivergenceType type : DivergenceType.values()) {
            Gauge.builder(
                            "parkpulse_divergences_total",
                            this,
                            m -> m.snapshot().divergencesByType().getOrDefault(type, 0L))
                    .tag("type", type.name())
                    .description("Contagem de divergencias por tipo")
                    .register(meterRegistry);
        }
    }

    /** Registra o resultado e a duração de uma execução de sincronização de conector nativo. */
    public void recordSyncRun(SourceType source, SyncStatus status, Duration duration) {
        recordSyncRun(source != null ? source.name() : UNKNOWN_SOURCE, status, duration);
    }

    /** Registra o resultado e a duração de uma execução de sincronização por chave dinâmica. */
    public void recordSyncRun(String sourceKey, SyncStatus status, Duration duration) {
        String sourceTag = (sourceKey != null && !sourceKey.isBlank()) ? sourceKey : UNKNOWN_SOURCE;
        String statusTag = status != null ? status.name() : UNKNOWN_SOURCE;

        Counter.builder("parkpulse_sync_runs_total")
                .tag("source", sourceTag)
                .tag("status", statusTag)
                .description("Total de execucoes de sincronizacao por conector e status")
                .register(meterRegistry)
                .increment();

        if (duration != null && !duration.isNegative()) {
            Timer.builder("parkpulse_sync_duration_seconds")
                    .tag("source", sourceTag)
                    .tag("status", statusTag)
                    .description("Duracao das execucoes de sincronizacao por conector e status")
                    .register(meterRegistry)
                    .record(duration);
        }
    }

    /** Registra a duração total de uma rodada de {@code direct:sync-all} e invalida o cache de gauges. */
    public void recordSyncAllDuration(Duration duration) {
        if (duration != null && !duration.isNegative()) {
            Timer.builder("parkpulse_sync_all_duration_seconds")
                    .description("Duracao total do ciclo direct:sync-all")
                    .register(meterRegistry)
                    .record(duration);
        }
        invalidateCache();
    }

    /** Incrementa o contador de falhas encaminhadas para a Dead Letter Channel ({@code direct:sync-dlq}). */
    public void recordDlqFailure(SourceType source) {
        recordDlqFailure(source != null ? source.name() : UNKNOWN_SOURCE);
    }

    /** Incrementa o contador de falhas encaminhadas para a DLQ por chave dinâmica de conector. */
    public void recordDlqFailure(String sourceKey) {
        String sourceTag = (sourceKey != null && !sourceKey.isBlank()) ? sourceKey : UNKNOWN_SOURCE;
        Counter.builder("parkpulse_sync_dlq_total")
                .tag("source", sourceTag)
                .description("Total de falhas de sincronizacao enviadas para a Dead Letter Channel")
                .register(meterRegistry)
                .increment();
    }

    /** Invalida o snapshot em cache para forçar recomputação na próxima leitura de gauges. */
    public void invalidateCache() {
        this.cachedSnapshot = null;
    }

    private ParkPulseMetricsSnapshot snapshot() {
        Instant now = clock.instant();
        CachedSnapshot current = cachedSnapshot;
        if (current != null && !isExpired(current, now)) {
            return current.snapshot();
        }
        synchronized (this) {
            current = cachedSnapshot;
            if (current != null && !isExpired(current, now)) {
                return current.snapshot();
            }
            ParkPulseMetricsSnapshot refreshed = loadSnapshot();
            cachedSnapshot = new CachedSnapshot(refreshed, now);
            return refreshed;
        }
    }

    private boolean isExpired(CachedSnapshot current, Instant now) {
        return Duration.between(current.capturedAt(), now).getSeconds() >= cacheTtlSeconds;
    }

    private ParkPulseMetricsSnapshot loadSnapshot() {
        DashboardSummary summary = dashboardSummaryService.getSummary();
        Map<SourceType, Long> sourceRecords = new EnumMap<>(SourceType.class);
        for (SourceType source : SourceType.values()) {
            sourceRecords.put(source, sourceRecordRepository.countBySourceType(source));
        }
        return new ParkPulseMetricsSnapshot(
                summary.totalMachines(),
                summary.machinesByBand(),
                Map.copyOf(sourceRecords),
                summary.divergencesByType(),
                summary.totalDivergentMachines(),
                summary.totalDivergences());
    }

    private record CachedSnapshot(ParkPulseMetricsSnapshot snapshot, Instant capturedAt) {
    }
}
