package com.parkpulse.integration.glpi;

/**
 * Resultado do teste de conexão com o GLPI (API v1 ou v2) exibido na tela de configuração.
 */
public record GlpiConnectionTestResult(
        boolean success,
        String message,
        Integer sampleCount,
        long elapsedMs) {

    /** Cria um resultado de sucesso com a quantidade de computadores retornados na amostra. */
    public static GlpiConnectionTestResult ok(int count, long elapsedMs) {
        return new GlpiConnectionTestResult(
                true,
                "Conexão com o GLPI estabelecida com sucesso.",
                count,
                elapsedMs);
    }

    /** Cria um resultado de falha com a mensagem de diagnóstico. */
    public static GlpiConnectionTestResult failure(String message, long elapsedMs) {
        return new GlpiConnectionTestResult(
                false,
                message != null && !message.isBlank() ? message : "Falha ao conectar no GLPI.",
                null,
                elapsedMs);
    }
}
