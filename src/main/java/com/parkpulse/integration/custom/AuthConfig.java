package com.parkpulse.integration.custom;

import java.util.Map;

/** Configurações não sensíveis de autenticação (segredos ficam em {@code encryptedSecrets}). */
public record AuthConfig(
        String username,
        String apiKeyName,
        String apiKeyLocation,
        String tokenUrl,
        String clientId,
        String scope,
        String oauthCredentialPlacement,
        String loginUrl,
        String loginMethod,
        Map<String, String> loginHeaders,
        String loginBodyTemplate,
        String loginTokenJsonPath,
        String sessionHeaderName,
        String logoutUrl,
        String bindDn) {

    public AuthConfig {
        apiKeyLocation = (apiKeyLocation == null || apiKeyLocation.isBlank())
                ? "HEADER"
                : apiKeyLocation.trim().toUpperCase();
        oauthCredentialPlacement = (oauthCredentialPlacement == null || oauthCredentialPlacement.isBlank())
                ? "BODY"
                : oauthCredentialPlacement.trim().toUpperCase();
        loginMethod = (loginMethod == null || loginMethod.isBlank())
                ? "POST"
                : loginMethod.trim().toUpperCase();
        loginHeaders = loginHeaders == null ? Map.of() : Map.copyOf(loginHeaders);
    }

    public static AuthConfig empty() {
        return new AuthConfig(
                "", "", "HEADER", "", "", "", "BODY", "", "POST", Map.of(), "", "", "", "", "");
    }
}
