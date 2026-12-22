package com.parkpulse.integration.dns;

import java.util.Locale;

/**
 * Formata exceções de conexão WinRM com a causa raiz e orientações acionáveis
 * para os erros mais comuns de TLS, hostname e autenticação NTLM.
 */
final class WinRmErrorFormatter {

    private static final String HINT_PKIX =
            " — Certificado HTTPS do servidor não confiável pela JVM. Coloque o arquivo .crt do servidor/CA "
                    + "na pasta montada em /app/certs (veja docker-compose.yml) e reinicie o container.";
    private static final String HINT_HOSTNAME =
            " — Use o FQDN do servidor (conforme o CN do certificado) no campo Servidor DNS em vez do endereço IP.";
    private static final String HINT_AUTH =
            " — Verifique o formato do usuário (DOMINIO\\usuario ou usuario@dominio), a senha e as permissões "
                    + "WinRM/DNS (Remote Management Users e DnsAdmins).";

    private WinRmErrorFormatter() {
    }

    /** Combina a mensagem principal, a causa raiz e uma dica contextual quando aplicável. */
    static String format(Throwable ex) {
        String base = trimToNull(ex.getMessage());
        String detail = rootCauseMessage(ex);
        String combined;
        if (base != null && detail != null && !detail.equals(base)) {
            combined = base + " (" + detail + ")";
        } else {
            combined = base != null ? base : (detail != null ? detail : ex.getClass().getSimpleName());
        }
        String normalized = combined.toLowerCase(Locale.ROOT);
        if (normalized.contains("pkix path building failed")
                || normalized.contains("unable to find valid certification path")) {
            return combined + HINT_PKIX;
        }
        if (normalized.contains("does not match the certificate subject")) {
            return combined + HINT_HOSTNAME;
        }
        if (normalized.contains("authorization loop detected")) {
            return combined + HINT_AUTH;
        }
        return combined;
    }

    /** Retorna a mensagem da causa raiz mais profunda de uma exceção. */
    static String rootCauseMessage(Throwable ex) {
        Throwable current = ex;
        String lastMessage = trimToNull(current.getMessage());
        int depth = 0;
        while (current.getCause() != null && current.getCause() != current && depth < 20) {
            current = current.getCause();
            String msg = trimToNull(current.getMessage());
            if (msg != null) {
                lastMessage = msg;
            }
            depth++;
        }
        return lastMessage != null ? lastMessage : current.getClass().getSimpleName();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
