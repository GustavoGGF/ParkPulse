package com.parkpulse.service;

import com.parkpulse.domain.SourceRecord;

/** Visão de um registro de conector customizado na tela de detalhe da máquina. */
public record CustomSourceRecordView(
        String sourceKey,
        String displayName,
        String category,
        SourceRecord record,
        String externalUrl) {
}
