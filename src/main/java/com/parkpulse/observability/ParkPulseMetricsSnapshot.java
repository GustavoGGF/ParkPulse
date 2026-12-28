package com.parkpulse.observability;

import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.SourceType;
import java.util.Map;

/** Snapshot imutável das métricas de negócio do ParkPulse para exposição via Micrometer. */
public record ParkPulseMetricsSnapshot(
        long totalMachines,
        Map<InactivityBand, Long> machinesByBand,
        Map<SourceType, Long> sourceRecordsByType,
        Map<DivergenceType, Long> divergencesByType,
        long totalDivergentMachines,
        long totalDivergences) {
}
