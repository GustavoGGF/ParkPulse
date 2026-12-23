package com.parkpulse.integration.meshcentral;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/** Propriedades de configuração do conector MeshCentral via WebSocket. */
@ConfigurationProperties(prefix = "parkpulse.connectors.meshcentral")
public record MeshCentralProperties(
        boolean enabled,
        String url,
        String authToken,
        String username,
        String password,
        int connectTimeoutMs,
        int readTimeoutMs) {

    /** Valida e normaliza URL, credenciais e timeouts do conector MeshCentral. */
    @ConstructorBinding
    public MeshCentralProperties {
        url = normalizeUrl(url);
        authToken = trimToNull(authToken);
        username = trimToNull(username);
        password = trimToNull(password);

        if (connectTimeoutMs < 0) {
            throw new IllegalArgumentException("connectTimeoutMs must be greater than or equal to 0");
        }
        if (readTimeoutMs < 0) {
            throw new IllegalArgumentException("readTimeoutMs must be greater than or equal to 0");
        }

        connectTimeoutMs = connectTimeoutMs == 0 ? 5_000 : connectTimeoutMs;
        readTimeoutMs = readTimeoutMs == 0 ? 15_000 : readTimeoutMs;
    }

    /** Indica se a URL e as credenciais mínimas estão configuradas. */
    public boolean isConfigured() {
        if (url == null) {
            return false;
        }
        return authToken != null || (username != null && password != null);
    }

    /** Converte a URL {@code ws://}/{@code wss://} para a URI do componente {@code vertx-websocket}. */
    public String toCamelWebsocketUri() {
        if (url == null) {
            return null;
        }
        boolean secure = url.startsWith("wss://");
        String withoutScheme = url;
        if (secure) {
            withoutScheme = url.substring("wss://".length());
        } else if (url.startsWith("ws://")) {
            withoutScheme = url.substring("ws://".length());
        }
        if (secure) {
            int slashIndex = withoutScheme.indexOf('/');
            String authority = slashIndex >= 0 ? withoutScheme.substring(0, slashIndex) : withoutScheme;
            String path = slashIndex >= 0 ? withoutScheme.substring(slashIndex) : "";
            if (!authority.contains(":")) {
                withoutScheme = authority + ":443" + path;
            }
        }
        String uri = "vertx-websocket:" + withoutScheme
                + "?sendToAll=false&fireWebSocketConnectionCheck=true"
                + "&handshakeTimeout=" + connectTimeoutMs;
        if (secure) {
            uri += "&sslContextParameters=#meshCentralSslContextParameters";
        }
        return uri;
    }

    /** Gera o cabeçalho {@code x-meshauth} em Base64 quando usuário e senha estiverem definidos. */
    public String buildMeshAuthHeader() {
        if (username == null || password == null) {
            return null;
        }
        String encodedUser = Base64.getEncoder().encodeToString(username.getBytes(StandardCharsets.UTF_8));
        String encodedPass = Base64.getEncoder().encodeToString(password.getBytes(StandardCharsets.UTF_8));
        return encodedUser + "," + encodedPass;
    }

    @Override
    public String toString() {
        return "MeshCentralProperties[enabled=" + enabled
                + ", url=" + url
                + ", authToken=" + (authToken != null ? "***" : null)
                + ", username=" + username
                + ", password=" + (password != null ? "***" : null)
                + ", connectTimeoutMs=" + connectTimeoutMs
                + ", readTimeoutMs=" + readTimeoutMs + "]";
    }

    private static String normalizeUrl(String value) {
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
