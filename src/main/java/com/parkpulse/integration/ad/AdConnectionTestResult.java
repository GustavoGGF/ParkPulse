package com.parkpulse.integration.ad;

/**
 * Resultado do teste de conexão LDAP/AD exibido na tela de configuração.
 */
public record AdConnectionTestResult(
        boolean success,
        String message,
        Integer sampleCount,
        long elapsedMs) {

    /** Cria um resultado de sucesso com a contagem de computadores encontrados. */
    public static AdConnectionTestResult ok(int count, long elapsedMs) {
        return new AdConnectionTestResult(
                true,
                "Conexão estabelecida com sucesso.",
                count,
                elapsedMs);
    }

    /** Cria um resultado de falha com a mensagem de diagnóstico. */
    public static AdConnectionTestResult failure(String message, long elapsedMs) {
        return new AdConnectionTestResult(
                false,
                message != null && !message.isBlank() ? message : "Falha ao conectar no Active Directory.",
                null,
                elapsedMs);
    }
}
