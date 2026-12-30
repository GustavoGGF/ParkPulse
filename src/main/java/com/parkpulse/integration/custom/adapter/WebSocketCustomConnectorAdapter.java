package com.parkpulse.integration.custom.adapter;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.parkpulse.domain.CustomConnectorAuthType;
import com.parkpulse.domain.CustomConnectorProtocol;
import com.parkpulse.integration.custom.AuthConfig;
import com.parkpulse.integration.custom.CustomConnectorAdapter;
import com.parkpulse.integration.custom.CustomConnectorDefinition;
import com.parkpulse.integration.custom.RawAssetRecord;
import com.parkpulse.integration.custom.WebSocketProtocolConfig;
import com.parkpulse.integration.custom.mapping.JsonPathExtractor;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;

/** Adapter request-response sobre {@code java.net.http.WebSocket} para conectores customizados. */
@Component
public class WebSocketCustomConnectorAdapter implements CustomConnectorAdapter {

    private final ObjectMapper objectMapper;

    public WebSocketCustomConnectorAdapter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public CustomConnectorProtocol protocol() {
        return CustomConnectorProtocol.WEBSOCKET;
    }

    /** Conecta via WebSocket, autentica, envia mensagem de solicitação e coleta o frame JSON correspondente. */
    @Override
    public List<RawAssetRecord> fetchRecords(CustomConnectorDefinition definition, int maxItemsOverride) {
        WebSocketProtocolConfig config = definition.webSocketConfig() != null
                ? definition.webSocketConfig()
                : WebSocketProtocolConfig.empty();
        if (config.wsUrl() == null || config.wsUrl().isBlank()) {
            throw new IllegalArgumentException("WebSocket URL must not be blank");
        }
        URI uri = URI.create(config.wsUrl().trim());
        String scheme = uri.getScheme();
        if (scheme == null || (!"ws".equalsIgnoreCase(scheme) && !"wss".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException("Only ws and wss URLs are allowed for WebSocket connectors");
        }

        HttpClient.Builder clientBuilder = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(500, definition.connectTimeoutMs())));
        if (definition.trustAllCerts()) {
            clientBuilder.sslContext(CustomTlsHelper.createTrustAllSslContext());
        }
        HttpClient client = clientBuilder.build();

        CompletableFuture<String> payloadFuture = new CompletableFuture<>();
        StringBuilder frameBuffer = new StringBuilder();

        WebSocket.Builder wsBuilder = client.newWebSocketBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(500, definition.connectTimeoutMs())));
        applyAuthHeaders(wsBuilder, definition);

        WebSocket.Listener listener = new WebSocket.Listener() {
            @Override
            public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                frameBuffer.append(data);
                if (last) {
                    String message = frameBuffer.toString();
                    frameBuffer.setLength(0);
                    if (matchesResponse(message, config)) {
                        payloadFuture.complete(message);
                    }
                }
                webSocket.request(1);
                return null;
            }

            @Override
            public void onError(WebSocket webSocket, Throwable error) {
                payloadFuture.completeExceptionally(error);
            }
        };

        WebSocket ws = null;
        try {
            ws = wsBuilder.buildAsync(uri, listener)
                    .get(Math.max(1000, definition.connectTimeoutMs()), TimeUnit.MILLISECONDS);
            if (definition.authType() == CustomConnectorAuthType.WS_AUTH_MESSAGE) {
                String authMsg = definition.secret("authMessage");
                if (!authMsg.isBlank()) {
                    ws.sendText(authMsg, true).get(5, TimeUnit.SECONDS);
                }
            }
            if (config.requestMessage() != null && !config.requestMessage().isBlank()) {
                ws.sendText(config.requestMessage(), true).get(5, TimeUnit.SECONDS);
            }

            String json = payloadFuture.get(Math.max(1000, definition.readTimeoutMs()), TimeUnit.MILLISECONDS);
            JsonNode root = objectMapper.readTree(json);
            List<JsonNode> items = JsonPathExtractor.extractArray(root, definition.mappingConfig().itemsPath());
            List<RawAssetRecord> records = new ArrayList<>();
            for (JsonNode item : items) {
                records.add(new RawAssetRecord(Map.of(), item.toString()));
                if (maxItemsOverride > 0 && records.size() >= maxItemsOverride) {
                    break;
                }
            }
            return records;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("WebSocket connector interrupted", ex);
        } catch (Exception ex) {
            throw new IllegalStateException("WebSocket connector failed: " + ex.getMessage(), ex);
        } finally {
            if (ws != null) {
                try {
                    ws.sendClose(WebSocket.NORMAL_CLOSURE, "done");
                } catch (Exception ignored) {
                    // Fechamento best-effort.
                }
            }
        }
    }

    private void applyAuthHeaders(WebSocket.Builder builder, CustomConnectorDefinition definition) {
        AuthConfig auth = definition.authConfig();
        switch (definition.authType()) {
            case BASIC -> {
                String raw = auth.username() + ":" + definition.secret("password");
                builder.header("Authorization", "Basic " + Base64.getEncoder()
                        .encodeToString(raw.getBytes(StandardCharsets.UTF_8)));
            }
            case BEARER_TOKEN -> {
                String token = definition.secret("token");
                if (!token.isBlank()) {
                    builder.header("Authorization", "Bearer " + token);
                }
            }
            case API_KEY -> {
                String name = auth.apiKeyName();
                String value = definition.secret("apiKeyValue");
                if (name != null && !name.isBlank() && !value.isBlank()
                        && !"QUERY_PARAM".equalsIgnoreCase(auth.apiKeyLocation())) {
                    builder.header(name.trim(), value);
                }
            }
            default -> {
                // Sem header adicional.
            }
        }
    }

    private boolean matchesResponse(String message, WebSocketProtocolConfig config) {
        if (config.responseMatchField() == null || config.responseMatchField().isBlank()
                || config.responseMatchValue() == null || config.responseMatchValue().isBlank()) {
            return true;
        }
        try {
            JsonNode root = objectMapper.readTree(message);
            String actual = JsonPathExtractor.extractText(root, config.responseMatchField());
            return actual != null && actual.equals(config.responseMatchValue().trim());
        } catch (Exception ex) {
            return false;
        }
    }
}
