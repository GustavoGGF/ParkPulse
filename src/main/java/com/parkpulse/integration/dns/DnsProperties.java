package com.parkpulse.integration.dns;

import java.util.Arrays;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Propriedades de configuração do conector DNS (via {@code application.yml} ou banco de dados).
 *
 * @param enabled indica se o conector DNS está habilitado
 * @param server endereço IP ou hostname do servidor DNS
 * @param port porta UDP/TCP do servidor DNS (padrão 53)
 * @param defaultZone zona/domínio padrão para compor FQDNs quando ausentes
 * @param reverseSubnets lista de sub-redes CIDR separada por vírgula para varredura reversa opcional
 * @param timeoutMs tempo limite de consulta DNS em milissegundos
 */
@ConfigurationProperties(prefix = "parkpulse.connectors.dns")
public record DnsProperties(
        boolean enabled,
        String server,
        int port,
        String defaultZone,
        String reverseSubnets,
        int timeoutMs) {

    /** Indica se as configurações mínimas obrigatórias (servidor DNS) estão preenchidas. */
    public boolean isConfigured() {
        return server != null && !server.isBlank();
    }

    /** Retorna a zona padrão normalizada (sem ponto inicial ou final) ou {@code null} se vazia. */
    public String normalizedDefaultZone() {
        if (defaultZone == null || defaultZone.isBlank()) {
            return null;
        }
        String trimmed = defaultZone.trim();
        while (trimmed.startsWith(".")) {
            trimmed = trimmed.substring(1);
        }
        while (trimmed.endsWith(".")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Retorna a lista de sub-redes CIDR configuradas, ignorando entradas vazias. */
    public List<String> parsedReverseSubnets() {
        if (reverseSubnets == null || reverseSubnets.isBlank()) {
            return List.of();
        }
        return Arrays.stream(reverseSubnets.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }
}
