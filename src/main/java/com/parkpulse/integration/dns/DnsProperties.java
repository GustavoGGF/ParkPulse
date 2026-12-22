package com.parkpulse.integration.dns;

import java.util.Arrays;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * Propriedades de configuração do conector DNS (via {@code application.yml} ou banco de dados).
 *
 * @param enabled indica se o conector DNS está habilitado
 * @param server endereço IP ou hostname do servidor DNS
 * @param port porta UDP/TCP do servidor DNS (padrão 53)
 * @param defaultZone zona/domínio padrão para compor FQDNs quando ausentes
 * @param reverseSubnets lista de sub-redes CIDR separada por vírgula para varredura reversa opcional
 * @param timeoutMs tempo limite de consulta DNS em milissegundos
 * @param winrmEnabled indica se a coleta direta no DNS Manager via WinRM está habilitada
 * @param winrmPort porta WinRM do Domain Controller (padrão 5986 HTTPS / 5985 HTTP)
 * @param winrmUseHttps indica se a conexão WinRM utiliza HTTPS (TLS)
 * @param winrmUsername usuário WinRM opcional (fallback para credenciais do AD quando vazio)
 * @param winrmPassword senha WinRM opcional (fallback para credenciais do AD quando vazia)
 * @param winrmTrustAllCerts indica se certificados TLS internos/autoassinados devem ser aceitos
 */
@ConfigurationProperties(prefix = "parkpulse.connectors.dns")
public record DnsProperties(
        boolean enabled,
        String server,
        int port,
        String defaultZone,
        String reverseSubnets,
        int timeoutMs,
        boolean winrmEnabled,
        int winrmPort,
        boolean winrmUseHttps,
        String winrmUsername,
        String winrmPassword,
        boolean winrmTrustAllCerts) {

    /** Construtor canônico vinculado às propriedades {@code parkpulse.connectors.dns.*}. */
    @ConstructorBinding
    public DnsProperties {
    }

    /** Construtor de conveniência para compatibilidade com chamadas legadas sem WinRM. */
    public DnsProperties(
            boolean enabled,
            String server,
            int port,
            String defaultZone,
            String reverseSubnets,
            int timeoutMs) {
        this(enabled, server, port, defaultZone, reverseSubnets, timeoutMs, false, 5986, true, null, null, true);
    }

    /** Indica se as configurações mínimas obrigatórias (servidor DNS) estão preenchidas. */
    public boolean isConfigured() {
        return server != null && !server.isBlank();
    }

    /** Retorna a porta WinRM efetiva (padrão 5986 para HTTPS ou 5985 para HTTP). */
    public int effectiveWinrmPort() {
        return winrmPort > 0 ? winrmPort : (winrmUseHttps ? 5986 : 5985);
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
