package com.parkpulse.integration.dns;

import java.util.Locale;

/**
 * Formata exceções de conexão WinRM com a causa raiz e orientações acionáveis
 * para os erros mais comuns de TLS, hostname e autenticação NTLM.
 */
final class WinRmErrorFormatter {

    private static final String MSG_PKIX =
            "Certificado HTTPS do servidor não é confiável. Marque a opção \"Aceitar certificado interno\" "
                    + "ou importe o certificado (.crt) da CA interna em /app/certs e reinicie o container.";
    private static final String MSG_HOSTNAME =
            "O endereço informado não corresponde ao certificado HTTPS do servidor. Use o FQDN do servidor "
                    + "no campo Servidor DNS ou marque a opção \"Aceitar certificado interno\".";
    private static final String MSG_AUTH =
            "Falha de autenticação no WinRM. Verifique o usuário (DOMINIO\\usuario ou usuario@dominio), "
                    + "a senha e as permissões WinRM/DNS (Remote Management Users e DnsAdmins).";
    private static final String MSG_MAX_SHELLS =
            "Limite de shells WinRM simultâneos atingido para este usuário no servidor DNS. "
                    + "Aguarde a expiração dos shells inativos, reinicie o serviço WinRM ou revise o "
                    + "parâmetro MaxShellsPerUser no servidor Windows.";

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
            return MSG_PKIX + " (Detalhe: " + combined + ")";
        }
        if (normalized.contains("does not match the certificate subject")) {
            return MSG_HOSTNAME + " (Detalhe: " + combined + ")";
        }
        if (normalized.contains("authorization loop detected")) {
            return MSG_AUTH + " (Detalhe: " + combined + ")";
        }
        if (normalized.contains("maximum number of concurrent shells")) {
            return MSG_MAX_SHELLS + " (Detalhe: " + combined + ")";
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
