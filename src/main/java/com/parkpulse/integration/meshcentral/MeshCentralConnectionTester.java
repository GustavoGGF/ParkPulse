package com.parkpulse.integration.meshcentral;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.stereotype.Component;

/** Executa teste de handshake WebSocket com o MeshCentral usando o {@link HttpClient} nativo do JDK 21. */
@Component
public class MeshCentralConnectionTester {

    /** Testa a conexão WebSocket usando as propriedades informadas. */
    public MeshCentralConnectionTestResult test(MeshCentralProperties properties) {
        long start = System.currentTimeMillis();
        if (properties == null || !properties.isConfigured()) {
            return MeshCentralConnectionTestResult.failure(
                    "Informe a URL WebSocket e credenciais (token ou usuário/senha) antes de testar.", 0L);
        }
        URI uri;
        try {
            uri = URI.create(properties.url());
            String scheme = uri.getScheme();
            if (scheme == null || (!scheme.equalsIgnoreCase("ws") && !scheme.equalsIgnoreCase("wss"))) {
                return MeshCentralConnectionTestResult.failure(
                        "A URL deve começar com ws:// ou wss://.", elapsedSince(start));
            }
        } catch (IllegalArgumentException ex) {
            return MeshCentralConnectionTestResult.failure(
                    "URL WebSocket inválida: " + ex.getMessage(), elapsedSince(start));
        }

        int timeoutMs = properties.connectTimeoutMs();
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(timeoutMs))
                .build();
        WebSocket.Builder builder = client.newWebSocketBuilder()
                .connectTimeout(Duration.ofMillis(timeoutMs));

        String meshAuth = properties.buildMeshAuthHeader();
        if (meshAuth != null) {
            builder.header(MeshCentralConnectorRoute.HEADER_MESH_AUTH, meshAuth);
        }

        try {
            WebSocket ws = builder.buildAsync(uri, new WebSocket.Listener() { })
                    .get(timeoutMs, TimeUnit.MILLISECONDS);
            long latency = elapsedSince(start);
            ws.sendClose(WebSocket.NORMAL_CLOSURE, "test-complete");
            return MeshCentralConnectionTestResult.ok(
                    "Conexão WebSocket estabelecida com sucesso.", latency);
        } catch (TimeoutException ex) {
            return MeshCentralConnectionTestResult.failure(
                    "Tempo esgotado ao conectar no MeshCentral (" + timeoutMs + " ms).", elapsedSince(start));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return MeshCentralConnectionTestResult.failure(
                    "Teste de conexão interrompido.", elapsedSince(start));
        } catch (Exception ex) {
            Throwable cause = ex instanceof CompletionException && ex.getCause() != null ? ex.getCause() : ex;
            return MeshCentralConnectionTestResult.failure(
                    "Falha ao conectar no MeshCentral: " + cause.getMessage(), elapsedSince(start));
        }
    }

    private static long elapsedSince(long startMs) {
        return Math.max(0L, System.currentTimeMillis() - startMs);
    }
}
