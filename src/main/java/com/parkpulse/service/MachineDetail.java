package com.parkpulse.service;

import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import java.util.Map;
import java.util.Set;

/** Visão detalhada de uma máquina com suas divergências e registros por fonte. */
public record MachineDetail(
        Machine machine,
        Set<DivergenceType> divergences,
        Map<SourceType, SourceRecord> recordsBySource) {

    public MachineDetail {
        divergences = divergences == null ? Set.of() : Set.copyOf(divergences);
        recordsBySource = recordsBySource == null ? Map.of() : Map.copyOf(recordsBySource);
    }

    /** Retorna o registro da fonte informada ou {@code null} quando ausente. */
    public SourceRecord recordFor(SourceType sourceType) {
        return recordsBySource.get(sourceType);
    }
}
