package com.parkpulse.integration.meshcentral;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Cliente WebSocket request-response baseado no {@link HttpClient} do JDK 21 para coletar a lista de
 * dispositivos ({@code {"action":"nodes"}}) do MeshCentral.
 */
@Component
public class MeshCentralWebSocketClient {

    private static final String HEADER_AUTHORIZATION = "Authorization";
    private static final Pattern SAFE_HOST_PATTERN =
            Pattern.compile("^[a-zA-Z0-9.-]+$|^\\[[0-9a-fA-F:]+\\]$");

    private final ObjectMapper objectMapper;

    public MeshCentralWebSocketClient(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * Abre uma conexão WebSocket autenticada no MeshCentral, envia {@code {"action":"nodes"}} e
     * aguarda o frame JSON contendo {@code "action":"nodes"} ou a chave {@code "nodes"}.
     */
    public String fetchNodesPayload(MeshCentralProperties properties) {
        if (properties == null || !properties.isConfigured()) {
            throw new IllegalArgumentException(
                    "MeshCentral URL and credentials (authToken or username/password) must be configured");
        }
        URI uri = parseWebSocketUri(properties.url());
        int connectTimeoutMs = properties.connectTimeoutMs();
        int readTimeoutMs = properties.readTimeoutMs();

        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .build();
        WebSocket.Builder builder = client.newWebSocketBuilder()
                .connectTimeout(Duration.ofMillis(connectTimeoutMs));
        applyAuthHeader(builder, properties);

        CompletableFuture<String> nodesFuture = new CompletableFuture<>();
        WebSocket.Listener listener = new NodesResponseListener(nodesFuture);

        WebSocket ws = null;
        try {
            ws = builder.buildAsync(uri, listener).get(connectTimeoutMs, TimeUnit.MILLISECONDS);
            ws.sendText(MeshCentralConnectorRoute.PAYLOAD_LIST_NODES, true)
                    .get(connectTimeoutMs, TimeUnit.MILLISECONDS);
            return nodesFuture.get(readTimeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException ex) {
            throw new IllegalStateException(
                    "Timed out waiting for MeshCentral WebSocket response (connectTimeoutMs="
                            + connectTimeoutMs + ", readTimeoutMs=" + readTimeoutMs + ")",
                    ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while fetching nodes from MeshCentral", ex);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
            throw new IllegalStateException(
                    "Failed to fetch nodes from MeshCentral: " + cause.getMessage(), cause);
        } finally {
            closeQuietly(ws);
        }
    }

    /** Valida e normaliza uma URL WebSocket (ws/wss) do MeshCentral contra destinos inválidos ou bloqueados. */
    public static URI parseWebSocketUri(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new IllegalArgumentException("MeshCentral URL must not be blank");
        }
        URI uri = URI.create(rawUrl.trim());
        String scheme = uri.getScheme();
        String safeScheme;
        if ("wss".equalsIgnoreCase(scheme)) {
            safeScheme = "wss";
        } else if ("ws".equalsIgnoreCase(scheme)) {
            safeScheme = "ws";
        } else {
            throw new IllegalArgumentException("MeshCentral URL must use ws:// or wss:// scheme: " + rawUrl);
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("MeshCentral URL must include a valid host: " + rawUrl);
        }
        if (uri.getUserInfo() != null) {
            throw new IllegalArgumentException("MeshCentral URL must not contain user info");
        }
        String normalizedHost = host.toLowerCase(Locale.ROOT);
        if (!SAFE_HOST_PATTERN.matcher(normalizedHost).matches() || isDisallowedHost(normalizedHost)) {
            throw new IllegalArgumentException("MeshCentral URL host is not allowed: " + host);
        }
        int port = uri.getPort();
        if (port != -1 && (port < 1 || port > 65535)) {
            throw new IllegalArgumentException("MeshCentral URL port is invalid: " + port);
        }
        if (uri.getFragment() != null) {
            throw new IllegalArgumentException("MeshCentral URL must not contain fragment");
        }
        String path = uri.getPath();
        if (path != null && (path.contains("..") || containsControlChar(path))) {
            throw new IllegalArgumentException("MeshCentral URL path is not allowed: " + path);
        }
        String query = uri.getQuery();
        if (query != null && containsControlChar(query)) {
            throw new IllegalArgumentException("MeshCentral URL query is not allowed");
        }
        try {
            return new URI(
                    safeScheme,
                    null,
                    normalizedHost,
                    port,
                    path,
                    query,
                    null);
        } catch (URISyntaxException ex) {
            throw new IllegalArgumentException("Invalid MeshCentral WebSocket URL: " + rawUrl, ex);
        }
    }

    private static boolean containsControlChar(String value) {
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch < 0x20 || ch == 0x7F) {
                return true;
            }
        }
        return false;
    }

    private static boolean isDisallowedHost(String host) {
        String unwrapped = host.startsWith("[") && host.endsWith("]")
                ? host.substring(1, host.length() - 1)
                : host;
        try {
            for (InetAddress address : InetAddress.getAllByName(unwrapped)) {
                if (address.isLinkLocalAddress()
                        || address.isAnyLocalAddress()
                        || address.isMulticastAddress()) {
                    return true;
                }
            }
        } catch (UnknownHostException ignored) {
            // Unresolvable internal/test hostnames already passed SAFE_HOST_PATTERN syntax validation.
        }
        return false;
    }

    private void applyAuthHeader(WebSocket.Builder builder, MeshCentralProperties properties) {
        String meshAuth = properties.buildMeshAuthHeader();
        if (meshAuth != null) {
            builder.header(MeshCentralConnectorRoute.HEADER_MESH_AUTH, meshAuth);
        } else if (properties.authToken() != null) {
            builder.header(HEADER_AUTHORIZATION, "Bearer " + properties.authToken());
        }
    }

    private boolean isNodesResponse(String message) {
        try {
            JsonNode root = objectMapper.readTree(message);
            return "nodes".equals(root.path("action").asText()) || root.has("nodes");
        } catch (JacksonException ex) {
            return false;
        }
    }

    private void closeQuietly(WebSocket ws) {
        if (ws == null) {
            return;
        }
        try {
            ws.sendClose(WebSocket.NORMAL_CLOSURE, "sync-complete");
        } catch (Exception ex) {
            ws.abort();
        }
    }

    private final class NodesResponseListener implements WebSocket.Listener {

        private final CompletableFuture<String> nodesFuture;
        private final StringBuilder buffer = new StringBuilder();

        private NodesResponseListener(CompletableFuture<String> nodesFuture) {
            this.nodesFuture = nodesFuture;
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            buffer.append(data);
            if (last) {
                String message = buffer.toString();
                buffer.setLength(0);
                if (isNodesResponse(message)) {
                    nodesFuture.complete(message);
                }
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            nodesFuture.completeExceptionally(error);
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            if (!nodesFuture.isDone()) {
                nodesFuture.completeExceptionally(new IllegalStateException(
                        "MeshCentral WebSocket closed before returning nodes (status="
                                + statusCode + ", reason=" + reason + ")"));
            }
            return null;
        }
    }
}
