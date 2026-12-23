package com.parkpulse.integration.meshcentral;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.stereotype.Component;

/**
 * Cliente WebSocket request-response baseado no {@link HttpClient} do JDK 21 para coletar a lista de
 * dispositivos ({@code {"action":"nodes"}}) do MeshCentral.
 */
@Component
public class MeshCentralWebSocketClient {

    private static final String HEADER_AUTHORIZATION = "Authorization";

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

    private URI parseWebSocketUri(String rawUrl) {
        URI uri = URI.create(rawUrl);
        String scheme = uri.getScheme();
        if (scheme == null || (!scheme.equalsIgnoreCase("ws") && !scheme.equalsIgnoreCase("wss"))) {
            throw new IllegalArgumentException("MeshCentral URL must use ws:// or wss:// scheme: " + rawUrl);
        }
        return uri;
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
        } catch (JsonProcessingException ex) {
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
