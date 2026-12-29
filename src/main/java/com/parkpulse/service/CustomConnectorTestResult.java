package com.parkpulse.service;

import com.parkpulse.integration.model.AssetSnapshot;
import java.util.List;

/** Resultado do teste de conectividade e pré-visualização de um conector customizado. */
public record CustomConnectorTestResult(
        boolean success,
        String message,
        long latencyMs,
        int rawCount,
        List<AssetSnapshot> sampleSnapshots,
        String rawPreviewJson) {

    public CustomConnectorTestResult {
        sampleSnapshots = sampleSnapshots == null ? List.of() : List.copyOf(sampleSnapshots);
    }

    /** Cria um resultado de falha com mensagem amigável. */
    public static CustomConnectorTestResult failure(String message, long latencyMs) {
        return new CustomConnectorTestResult(false, message, latencyMs, 0, List.of(), null);
    }
}
