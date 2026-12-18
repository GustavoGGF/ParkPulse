package com.parkpulse.integration.meshcentral;

/** Resultado do teste de conectividade WebSocket com o MeshCentral. */
public record MeshCentralConnectionTestResult(boolean success, String message, long latencyMs) {

    /** Cria um resultado de sucesso com a latência medida em milissegundos. */
    public static MeshCentralConnectionTestResult ok(String message, long latencyMs) {
        return new MeshCentralConnectionTestResult(true, message, latencyMs);
    }

    /** Cria um resultado de falha com mensagem amigável e latência decorrida. */
    public static MeshCentralConnectionTestResult failure(String message, long latencyMs) {
        return new MeshCentralConnectionTestResult(false, message, latencyMs);
    }
}
