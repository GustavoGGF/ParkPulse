package com.parkpulse.service;

import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;

/** Resultado da reconciliação de um snapshot indicando criação ou atualização de entidades. */
public record ReconciliationResult(
        Machine machine,
        SourceRecord sourceRecord,
        boolean machineCreated,
        boolean sourceRecordCreated) {
}
