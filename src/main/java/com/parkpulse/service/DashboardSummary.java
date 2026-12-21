package com.parkpulse.service;

import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import java.util.Map;
import java.util.Optional;

/** DTO consolidado com os KPIs exibidos no dashboard principal do ParkPulse. */
public record DashboardSummary(
        long totalMachines,
        Map<InactivityBand, Long> machinesByBand,
        long totalDivergentMachines,
        long totalDivergences,
        Map<DivergenceType, Long> divergencesByType,
        Optional<SyncRunSummary> lastSyncRun) {

    /** Retorna o total de máquinas para a faixa de inatividade informada. */
    public long countByBand(InactivityBand band) {
        return machinesByBand.getOrDefault(band, 0L);
    }

    /** Retorna o total de ocorrências para o tipo de divergência informado. */
    public long countByDivergenceType(DivergenceType type) {
        return divergencesByType.getOrDefault(type, 0L);
    }
}
