package com.parkpulse.service;

import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Visão detalhada de uma máquina com suas divergências, registros nativos, customizados, resumo DNS e link GLPI. */
public record MachineDetail(
        Machine machine,
        Set<DivergenceType> divergences,
        Map<SourceType, SourceRecord> recordsBySource,
        DnsRecordSummary dnsSummary,
        String glpiMachineUrl,
        DnsOfflineEstimate dnsOfflineEstimate,
        List<CustomSourceRecordView> customRecords,
        List<CustomConnectorDivergence> customDivergences) {

    public MachineDetail(
            Machine machine,
            Set<DivergenceType> divergences,
            Map<SourceType, SourceRecord> recordsBySource) {
        this(machine, divergences, recordsBySource, null, null, null, List.of(), List.of());
    }

    public MachineDetail(
            Machine machine,
            Set<DivergenceType> divergences,
            Map<SourceType, SourceRecord> recordsBySource,
            DnsRecordSummary dnsSummary) {
        this(machine, divergences, recordsBySource, dnsSummary, null, null, List.of(), List.of());
    }

    public MachineDetail(
            Machine machine,
            Set<DivergenceType> divergences,
            Map<SourceType, SourceRecord> recordsBySource,
            DnsRecordSummary dnsSummary,
            String glpiMachineUrl) {
        this(machine, divergences, recordsBySource, dnsSummary, glpiMachineUrl, null, List.of(), List.of());
    }

    public MachineDetail(
            Machine machine,
            Set<DivergenceType> divergences,
            Map<SourceType, SourceRecord> recordsBySource,
            DnsRecordSummary dnsSummary,
            String glpiMachineUrl,
            DnsOfflineEstimate dnsOfflineEstimate) {
        this(
                machine,
                divergences,
                recordsBySource,
                dnsSummary,
                glpiMachineUrl,
                dnsOfflineEstimate,
                List.of(),
                List.of());
    }

    public MachineDetail {
        divergences = divergences == null ? Set.of() : Set.copyOf(divergences);
        recordsBySource = recordsBySource == null ? Map.of() : Map.copyOf(recordsBySource);
        customRecords = customRecords == null ? List.of() : List.copyOf(customRecords);
        customDivergences = customDivergences == null ? List.of() : List.copyOf(customDivergences);
    }

    /** Retorna o registro da fonte nativa informada ou {@code null} quando ausente. */
    public SourceRecord recordFor(SourceType sourceType) {
        return recordsBySource.get(sourceType);
    }
}
