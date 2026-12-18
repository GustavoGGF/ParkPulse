package com.parkpulse.integration.glpi;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * Propriedades de configuração do conector GLPI REST API (v1 {@code apirest.php} e v2 OAuth2).
 */
@ConfigurationProperties(prefix = "parkpulse.connectors.glpi")
public record GlpiProperties(
        boolean enabled,
        GlpiApiVersion apiVersion,
        String baseUrl,
        String appToken,
        String userToken,
        String oauthClientId,
        String oauthClientSecret,
        String oauthUsername,
        String oauthPassword,
        String oauthScope,
        int pageSize,
        int connectTimeoutMs,
        int readTimeoutMs) {

    /** Construtor de conveniência para configurações da API v1. */
    public GlpiProperties(
            boolean enabled,
            String baseUrl,
            String appToken,
            String userToken,
            int pageSize,
            int connectTimeoutMs,
            int readTimeoutMs) {
        this(enabled, GlpiApiVersion.V1, baseUrl, appToken, userToken,
                null, null, null, null, "api", pageSize, connectTimeoutMs, readTimeoutMs);
    }

    /** Valida e normaliza as configurações do conector GLPI. */
    @ConstructorBinding
    public GlpiProperties {
        apiVersion = apiVersion == null ? GlpiApiVersion.V1 : apiVersion;
        baseUrl = normalizeBaseUrl(baseUrl);
        appToken = trimToNull(appToken);
        userToken = trimToNull(userToken);
        oauthClientId = trimToNull(oauthClientId);
        oauthClientSecret = trimToNull(oauthClientSecret);
        oauthUsername = trimToNull(oauthUsername);
        oauthPassword = trimToNull(oauthPassword);
        String trimmedScope = trimToNull(oauthScope);
        oauthScope = trimmedScope == null ? "api" : trimmedScope;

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

    /** Indica se os campos obrigatórios para a versão da API selecionada estão preenchidos. */
    public boolean isConfigured() {
        if (baseUrl == null) {
            return false;
        }
        if (apiVersion == GlpiApiVersion.V2) {
            return oauthClientId != null && oauthClientSecret != null;
        }
        return appToken != null && userToken != null;
    }

    /** Resolve a URL do endpoint de token OAuth2 da API v2. */
    public String resolveV2TokenUrl() {
        if (baseUrl == null) {
            return null;
        }
        int apiPhpIndex = baseUrl.indexOf("/api.php");
        if (apiPhpIndex >= 0) {
            return baseUrl.substring(0, apiPhpIndex + "/api.php".length()) + "/token";
        }
        return baseUrl + "/token";
    }

    /** Resolve a URL do endpoint de computadores da API v2. */
    public String resolveV2ComputersUrl() {
        return baseUrl == null ? null : baseUrl + "/Assets/Computer";
    }

    @Override
    public String toString() {
        return "GlpiProperties[enabled=" + enabled
                + ", apiVersion=" + apiVersion
                + ", baseUrl=" + baseUrl
                + ", appToken=" + (appToken != null ? "***" : null)
                + ", userToken=" + (userToken != null ? "***" : null)
                + ", oauthClientId=" + oauthClientId
                + ", oauthClientSecret=" + (oauthClientSecret != null ? "***" : null)
                + ", oauthUsername=" + oauthUsername
                + ", oauthPassword=" + (oauthPassword != null ? "***" : null)
                + ", oauthScope=" + oauthScope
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