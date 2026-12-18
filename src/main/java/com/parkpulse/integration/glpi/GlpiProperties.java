package com.parkpulse.integration.glpi;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Propriedades de configuração do conector GLPI REST API carregadas via variáveis de ambiente.
 */
@ConfigurationProperties(prefix = "parkpulse.connectors.glpi")
public record GlpiProperties(
        boolean enabled,
        String baseUrl,
        String appToken,
        String userToken,
        int pageSize,
        int connectTimeoutMs,
        int readTimeoutMs) {

    /** Valida e normaliza as configurações do conector GLPI. */
    public GlpiProperties {
        baseUrl = normalizeBaseUrl(baseUrl);
        appToken = trimToNull(appToken);
        userToken = trimToNull(userToken);

        if (pageSize < 0) {
            throw new IllegalArgumentException("pageSize must be greater than or equal to 0");
        }
        if (connectTimeoutMs < 0) {
            throw new IllegalArgumentException("connectTimeoutMs must be greater than or equal to 0");
        }
        if (readTimeoutMs < 0) {
            throw new IllegalArgumentException("readTimeoutMs must be greater than or equal to 0");
        }

        pageSize = pageSize == 0 ? 200 : pageSize;
        connectTimeoutMs = connectTimeoutMs == 0 ? 5_000 : connectTimeoutMs;
        readTimeoutMs = readTimeoutMs == 0 ? 15_000 : readTimeoutMs;
    }

    /** Indica se URL base, app_token e user_token estão preenchidos. */
    public boolean isConfigured() {
        return baseUrl != null && appToken != null && userToken != null;
    }

    @Override
    public String toString() {
        return "GlpiProperties[enabled=" + enabled
                + ", baseUrl=" + baseUrl
                + ", appToken=" + (appToken != null ? "***" : null)
                + ", userToken=" + (userToken != null ? "***" : null)
                + ", pageSize=" + pageSize
                + ", connectTimeoutMs=" + connectTimeoutMs
                + ", readTimeoutMs=" + readTimeoutMs + "]";
    }

    private static String normalizeBaseUrl(String value) {
        String trimmed = trimToNull(value);
        if (trimmed == null) {
            return null;
        }
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}