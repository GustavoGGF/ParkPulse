package com.parkpulse.integration.dns;

/**
 * Resultado do teste de conectividade com o servidor DNS configurado.
 *
 * @param success indica se a consulta de teste foi concluída com sucesso
 * @param message mensagem descritiva do resultado para exibição na interface
 */
public record DnsConnectionTestResult(boolean success, String message) {
}
