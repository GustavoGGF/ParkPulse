package com.parkpulse.integration.glpi;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Componente responsável por testar a conectividade e autenticação com a REST API do GLPI (v1 e v2).
 */
@Component
public class GlpiConnectionTester {

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final GlpiResponseParser responseParser;

    @Autowired
    public GlpiConnectionTester(ObjectMapper objectMapper, GlpiResponseParser responseParser) {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(), objectMapper, responseParser);
    }

    GlpiConnectionTester(HttpClient httpClient, ObjectMapper objectMapper, GlpiResponseParser responseParser) {
        this.httpClient = httpClient;
        this.objectMapper = objectMapper;
        this.responseParser = responseParser;
    }

    /** Executa um teste rápido de autenticação e leitura de amostra de computadores no GLPI. */
    public GlpiConnectionTestResult testConnection(GlpiProperties settings) {
        long startNanos = System.nanoTime();
        if (settings == null || !settings.isConfigured()) {
            return GlpiConnectionTestResult.failure(
                    "Preencha a URL Base e as credenciais obrigatórias antes de testar.",
                    elapsedMs(startNanos));
        }
        try {
            return settings.apiVersion() == GlpiApiVersion.V2
                    ? testV2(settings, startNanos)
                    : testV1(settings, startNanos);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return GlpiConnectionTestResult.failure(
                    "Teste de conexão interrompido: " + ex.getMessage(),
                    elapsedMs(startNanos));
        } catch (Exception ex) {
            return GlpiConnectionTestResult.failure(
                    "Falha ao conectar no GLPI: " + ex.getMessage(),
                    elapsedMs(startNanos));
        }
    }

    private GlpiConnectionTestResult testV2(GlpiProperties settings, long startNanos)
            throws IOException, InterruptedException {
        Duration readTimeout = Duration.ofMillis(Math.max(1000, settings.readTimeoutMs()));
        boolean passwordGrant = settings.oauthUsername() != null && settings.oauthPassword() != null;
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("grant_type", passwordGrant ? "password" : "client_credentials");
        payload.put("client_id", settings.oauthClientId());
        payload.put("client_secret", settings.oauthClientSecret());
        payload.put("scope", settings.oauthScope());
        if (passwordGrant) {
            payload.put("username", settings.oauthUsername());
            payload.put("password", settings.oauthPassword());
        }

        HttpRequest tokenRequest = HttpRequest.newBuilder(URI.create(settings.resolveV2TokenUrl()))
                .timeout(readTimeout)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(payload)))
                .build();
        HttpResponse<String> tokenResponse = httpClient.send(tokenRequest, HttpResponse.BodyHandlers.ofString());
        if (!isSuccess(tokenResponse.statusCode())) {
            return GlpiConnectionTestResult.failure(
                    "GLPI retornou HTTP " + tokenResponse.statusCode()
                            + " ao autenticar via OAuth2. Verifique Client ID, Client Secret, usuário/senha e escopo.",
                    elapsedMs(startNanos));
        }

        String accessToken = responseParser.extractAccessToken(tokenResponse.body());
        HttpRequest computersRequest = HttpRequest.newBuilder(
                        URI.create(settings.baseUrl() + "/Assets/Computer?start=0&limit=5"))
                .timeout(readTimeout)
                .header("Authorization", "Bearer " + accessToken)
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<String> computersResponse = httpClient.send(computersRequest, HttpResponse.BodyHandlers.ofString());
        if (!isSuccess(computersResponse.statusCode())) {
            return GlpiConnectionTestResult.failure(
                    "GLPI retornou HTTP " + computersResponse.statusCode()
                            + " ao consultar computadores (/Assets/Computer).",
                    elapsedMs(startNanos));
        }

        List<GlpiComputerEntry> entries = responseParser.parseComputers(computersResponse.body());
        return GlpiConnectionTestResult.ok(entries.size(), elapsedMs(startNanos));
    }

    private GlpiConnectionTestResult testV1(GlpiProperties settings, long startNanos)
            throws IOException, InterruptedException {
        Duration readTimeout = Duration.ofMillis(Math.max(1000, settings.readTimeoutMs()));
        HttpRequest initRequest = HttpRequest.newBuilder(URI.create(settings.baseUrl() + "/initSession"))
                .timeout(readTimeout)
                .header("App-Token", settings.appToken())
                .header("Authorization", "user_token " + settings.userToken())
                .header("Accept", "application/json")
                .GET()
                .build();
        HttpResponse<String> initResponse = httpClient.send(initRequest, HttpResponse.BodyHandlers.ofString());
        if (!isSuccess(initResponse.statusCode())) {
            return GlpiConnectionTestResult.failure(
                    "GLPI retornou HTTP " + initResponse.statusCode()
                            + " em initSession. Verifique URL, App-Token e User-Token.",
                    elapsedMs(startNanos));
        }

        String sessionToken = responseParser.extractSessionToken(initResponse.body());
        try {
            HttpRequest computersRequest = HttpRequest.newBuilder(
                            URI.create(settings.baseUrl() + "/Computer?range=0-4&expand_dropdowns=true"))
                    .timeout(readTimeout)
                    .header("App-Token", settings.appToken())
                    .header("Session-Token", sessionToken)
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<String> computersResponse = httpClient.send(
                    computersRequest, HttpResponse.BodyHandlers.ofString());
            if (!isSuccess(computersResponse.statusCode())) {
                return GlpiConnectionTestResult.failure(
                        "GLPI retornou HTTP " + computersResponse.statusCode()
                                + " ao consultar computadores (/Computer).",
                        elapsedMs(startNanos));
            }
            List<GlpiComputerEntry> entries = responseParser.parseComputers(computersResponse.body());
            return GlpiConnectionTestResult.ok(entries.size(), elapsedMs(startNanos));
        } finally {
            killSessionQuietly(settings, sessionToken, readTimeout);
        }
    }

    private void killSessionQuietly(GlpiProperties settings, String sessionToken, Duration readTimeout) {
        try {
            HttpRequest killRequest = HttpRequest.newBuilder(URI.create(settings.baseUrl() + "/killSession"))
                    .timeout(readTimeout)
                    .header("App-Token", settings.appToken())
                    .header("Session-Token", sessionToken)
                    .GET()
                    .build();
            httpClient.send(killRequest, HttpResponse.BodyHandlers.discarding());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (Exception ignored) {
            // Melhor esforço para encerrar sessão temporária de teste.
        }
    }

    private static boolean isSuccess(int statusCode) {
        return statusCode >= 200 && statusCode < 300;
    }

    private static long elapsedMs(long startNanos) {
        return Math.max(0L, (System.nanoTime() - startNanos) / 1_000_000L);
    }
}
