package com.parkpulse.integration.normalization;

import java.util.Locale;
import java.util.regex.Pattern;

/** Utilitário imutável para normalização de identificadores primários e secundários de ativos. */
public final class IdentityNormalizer {

    private static final Pattern HOSTNAME_INVALID_CHARS = Pattern.compile("[^A-Za-z0-9-]");
    private static final Pattern HOSTNAME_EDGE_HYPHENS = Pattern.compile("(?:^-+)|(?:-+$)");
    private static final Pattern FQDN_TRAILING_DOTS = Pattern.compile("\\.+$");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern MAC_SEPARATORS = Pattern.compile("[:\\-.\\s]+");
    private static final Pattern MAC_HEX_12 = Pattern.compile("^[0-9A-F]{12}$");

    private IdentityNormalizer() {
    }

    /**
     * Normaliza o hostname removendo sufixo de domínio, caracteres inválidos e convertendo para maiúsculas.
     *
     * @param rawHostname hostname bruto coletado da fonte
     * @return hostname normalizado (ex.: {@code PC-FIN-01}) ou {@code null} se inválido/vazio
     */
    public static String normalizeHostname(String rawHostname) {
        if (rawHostname == null || rawHostname.isBlank()) {
            return null;
        }
        String candidate = rawHostname.trim();
        int dotIndex = candidate.indexOf('.');
        if (dotIndex >= 0) {
            candidate = candidate.substring(0, dotIndex);
        }
        candidate = HOSTNAME_INVALID_CHARS.matcher(candidate).replaceAll("");
        candidate = HOSTNAME_EDGE_HYPHENS.matcher(candidate).replaceAll("");
        if (candidate.isEmpty()) {
            return null;
        }
        return candidate.toUpperCase(Locale.ROOT);
    }

    /**
     * Normaliza o FQDN removendo espaços, ponto final de DNS e convertendo para minúsculas.
     *
     * @param rawFqdn FQDN bruto coletado da fonte
     * @return FQDN normalizado ou {@code null} se inválido/vazio
     */
    public static String normalizeFqdn(String rawFqdn) {
        if (rawFqdn == null || rawFqdn.isBlank()) {
            return null;
        }
        String candidate = WHITESPACE.matcher(rawFqdn.trim()).replaceAll("");
        candidate = FQDN_TRAILING_DOTS.matcher(candidate).replaceAll("");
        if (candidate.isEmpty()) {
            return null;
        }
        return candidate.toLowerCase(Locale.ROOT);
    }

    /**
     * Normaliza o número de série removendo espaços internos e convertendo para maiúsculas.
     *
     * @param rawSerialNumber número de série bruto
     * @return número de série normalizado ou {@code null} se inválido/vazio
     */
    public static String normalizeSerialNumber(String rawSerialNumber) {
        if (rawSerialNumber == null || rawSerialNumber.isBlank()) {
            return null;
        }
        String candidate = WHITESPACE.matcher(rawSerialNumber.trim()).replaceAll("");
        if (candidate.isEmpty()) {
            return null;
        }
        return candidate.toUpperCase(Locale.ROOT);
    }

    /**
     * Normaliza um endereço MAC para o formato canônico {@code AA:BB:CC:DD:EE:FF}.
     *
     * @param rawMacAddress endereço MAC bruto em qualquer formato comum
     * @return endereço MAC formatado ou {@code null} se inválido/vazio
     */
    public static String normalizeMacAddress(String rawMacAddress) {
        if (rawMacAddress == null || rawMacAddress.isBlank()) {
            return null;
        }
        String hex = MAC_SEPARATORS.matcher(rawMacAddress.trim()).replaceAll("").toUpperCase(Locale.ROOT);
        if (!MAC_HEX_12.matcher(hex).matches()) {
            return null;
        }
        StringBuilder formatted = new StringBuilder(17);
        for (int i = 0; i < hex.length(); i += 2) {
            if (i > 0) {
                formatted.append(':');
            }
            formatted.append(hex, i, i + 2);
        }
        return formatted.toString();
    }
}