package com.parkpulse.service;

import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.repository.SyncRunRepository;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serviço responsável por consolidar as métricas exibidas no dashboard principal. */
@Service
public class DashboardSummaryService {

    private final MachineRepository machineRepository;
    private final DivergenceDetectionService divergenceDetectionService;
    private final SyncRunRepository syncRunRepository;

    public DashboardSummaryService(
            MachineRepository machineRepository,
            DivergenceDetectionService divergenceDetectionService,
            SyncRunRepository syncRunRepository) {
        this.machineRepository = machineRepository;
        this.divergenceDetectionService = divergenceDetectionService;
        this.syncRunRepository = syncRunRepository;
    }

    /** Calcula os totais por faixa de inatividade, divergências e última execução de sincronização. */
    @Transactional(readOnly = true)
    public DashboardSummary getSummary() {
        Map<InactivityBand, Long> machinesByBand = new EnumMap<>(InactivityBand.class);
        long totalMachines = 0L;
        for (InactivityBand band : InactivityBand.values()) {
            long count = machineRepository.countByInactivityBand(band);
            machinesByBand.put(band, count);
            totalMachines += count;
        }

        Map<DivergenceType, Long> divergencesByType = new EnumMap<>(DivergenceType.class);
        for (DivergenceType type : DivergenceType.values()) {
            divergencesByType.put(type, 0L);
        }

        List<MachineDivergence> detected = divergenceDetectionService.detectAll();
        long totalDivergentMachines = 0L;
        long totalDivergences = 0L;
        for (MachineDivergence item : detected) {
            if (!item.divergences().isEmpty()) {
                totalDivergentMachines++;
                for (DivergenceType type : item.divergences()) {
                    divergencesByType.merge(type, 1L, Long::sum);
                    totalDivergences++;
                }
            }
        }

        Optional<SyncRunSummary> lastSyncRun = syncRunRepository.findTop10ByOrderByStartedAtDesc()
                .stream()
                .findFirst()
                .map(SyncRunSummary::from);

        return new DashboardSummary(
                totalMachines,
                Map.copyOf(machinesByBand),
                totalDivergentMachines,
                totalDivergences,
                Map.copyOf(divergencesByType),
                lastSyncRun);
    }
}
