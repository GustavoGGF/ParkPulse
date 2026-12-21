package com.parkpulse.service;

import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.repository.SourceRecordRepository;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serviço responsável por montar o detalhe completo de uma máquina com seus SourceRecords. */
@Service
public class MachineDetailService {

    private final DivergenceDetectionService divergenceDetectionService;
    private final SourceRecordRepository sourceRecordRepository;

    public MachineDetailService(
            DivergenceDetectionService divergenceDetectionService,
            SourceRecordRepository sourceRecordRepository) {
        this.divergenceDetectionService = divergenceDetectionService;
        this.sourceRecordRepository = sourceRecordRepository;
    }

    /** Busca os detalhes e divergências de uma máquina pelo seu identificador. */
    @Transactional(readOnly = true)
    public Optional<MachineDetail> findDetail(Long machineId) {
        return divergenceDetectionService.detectForMachine(machineId).map(machineDivergence -> {
            List<SourceRecord> records = sourceRecordRepository.findByMachineId(machineId);
            Map<SourceType, SourceRecord> byType = new EnumMap<>(SourceType.class);
            for (SourceRecord record : records) {
                byType.merge(record.getSourceType(), record, (existing, candidate) ->
                        candidate.getUpdatedAt().isAfter(existing.getUpdatedAt()) ? candidate : existing);
            }
            return new MachineDetail(
                    machineDivergence.machine(), machineDivergence.divergences(), Map.copyOf(byType));
        });
    }
}
