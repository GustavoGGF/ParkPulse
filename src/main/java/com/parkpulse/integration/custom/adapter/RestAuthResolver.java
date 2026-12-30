package com.parkpulse.integration.custom.adapter;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.parkpulse.domain.CustomConnectorAuthType;
import com.parkpulse.integration.custom.AuthConfig;
import com.parkpulse.integration.custom.CustomConnectorDefinition;
import com.parkpulse.integration.custom.mapping.JsonPathExtractor;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Resolve cabeçalhos, query params e sessões prévias de autenticação para conectores REST. */
@Component
public class RestAuthResolver {

    private final ObjectMapper objectMapper;

    public RestAuthResolver(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** Contexto autenticado aplicável às requisições REST, com suporte a logout ao final. */
    public record ResolvedAuth(
            Map<String, String> headers,
            Map<String, String> queryParams,
            Runnable logoutAction) implements AutoCloseable {

        @Override
        public void close() {
            if (logoutAction != null) {
                logoutAction.run();
            }
        }
    }

    /** Resolve credenciais para o {@link CustomConnectorAuthType} configurado. */
    public ResolvedAuth resolve(CustomConnectorDefinition definition, HttpClient httpClient) {
        AuthConfig auth = definition.authConfig();
        CustomConnectorAuthType type = definition.authType() != null ? definition.authType() : CustomConnectorAuthType.NONE;
        Map<String, String> headers = new LinkedHashMap<>();
        Map<String, String> queryParams = new LinkedHashMap<>();
        Duration timeout = Duration.ofMillis(Math.max(1000, definition.readTimeoutMs()));

        return switch (type) {
            case BASIC -> {
                String credentials = auth.username() + ":" + definition.secret("password");
                headers.put("Authorization", "Basic " + Base64.getEncoder()
                        .encodeToString(credentials.getBytes(StandardCharsets.UTF_8)));
                yield new ResolvedAuth(headers, queryParams, null);
            }
            case BEARER_TOKEN -> {
                String token = definition.secret("token");
                if (!token.isBlank()) {
                    headers.put("Authorization", "Bearer " + token);
                }
                yield new ResolvedAuth(headers, queryParams, null);
            }
            case API_KEY -> {
                String keyName = auth.apiKeyName() != null ? auth.apiKeyName().trim() : "";
                String keyValue = definition.secret("apiKeyValue");
                if (!keyName.isBlank() && !keyValue.isBlank()) {
                    if ("QUERY_PARAM".equalsIgnoreCase(auth.apiKeyLocation())) {
                        queryParams.put(keyName, keyValue);
                    } else {
                        headers.put(keyName, keyValue);
                    }
                }
                yield new ResolvedAuth(headers, queryParams, null);
            }
            case OAUTH2_CLIENT_CREDENTIALS -> {
                String accessToken = requestOAuthToken(
                        httpClient, auth, definition, CustomConnectorAuthType.OAUTH2_CLIENT_CREDENTIALS, timeout);
                headers.put("Authorization", "Bearer " + accessToken);
                yield new ResolvedAuth(headers, queryParams, null);
            }
            case OAUTH2_PASSWORD -> {
                String accessToken = requestOAuthToken(
                        httpClient, auth, definition, CustomConnectorAuthType.OAUTH2_PASSWORD, timeout);
                headers.put("Authorization", "Bearer " + accessToken);
                yield new ResolvedAuth(headers, queryParams, null);
            }
            case SESSION_LOGIN -> resolveSessionLogin(httpClient, auth, definition, timeout);
            default -> new ResolvedAuth(headers, queryParams, null);
        };
    }

    private String requestOAuthToken(
            HttpClient httpClient,
            AuthConfig auth,
            CustomConnectorDefinition definition,
            CustomConnectorAuthType authType,
            Duration timeout) {
        if (auth.tokenUrl() == null || auth.tokenUrl().isBlank()) {
            throw new IllegalArgumentException("OAuth2 tokenUrl must not be blank");
        }
        String clientId = auth.clientId() != null ? auth.clientId().trim() : "";
        String clientSecret = definition.secret("clientSecret");
        boolean passwordGrant = authType == CustomConnectorAuthType.OAUTH2_PASSWORD;
        Map<String, String> form = new LinkedHashMap<>();
        form.put("grant_type", passwordGrant ? "password" : "client_credentials");
        if (auth.scope() != null && !auth.scope().isBlank()) {
            form.put("scope", auth.scope().trim());
        }
        if (passwordGrant) {
            form.put("username", auth.username() != null ? auth.username() : "");
            form.put("password", definition.secret("oauthPassword"));
        }

        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(auth.tokenUrl().trim()))
                .timeout(timeout)
                .header("Content-Type", "application/x-www-form-urlencoded");
        if ("BASIC_HEADER".equalsIgnoreCase(auth.oauthCredentialPlacement())) {
            String basic = Base64.getEncoder()
                    .encodeToString((clientId + ":" + clientSecret).getBytes(StandardCharsets.UTF_8));
            req.header("Authorization", "Basic " + basic);
        } else {
            form.put("client_id", clientId);
            if (!clientSecret.isBlank()) {
                form.put("client_secret", clientSecret);
            }
        }
        String body = encodeForm(form);
        try {
            HttpResponse<String> response = httpClient.send(
                    req.POST(HttpRequest.BodyPublishers.ofString(body)).build(),
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("OAuth2 token request failed with HTTP " + response.statusCode());
            }
            JsonNode root = objectMapper.readTree(response.body());
            String token = JsonPathExtractor.extractText(root, "$.access_token");
            if (token == null || token.isBlank()) {
                throw new IllegalStateException("OAuth2 token response missing access_token");
            }
            return token;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("OAuth2 token request interrupted", ex);
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("OAuth2 token request failed: " + ex.getMessage(), ex);
        }
    }

    private ResolvedAuth resolveSessionLogin(
            HttpClient httpClient, AuthConfig auth, CustomConnectorDefinition definition, Duration timeout) {
        if (auth.loginUrl() == null || auth.loginUrl().isBlank()) {
            throw new IllegalArgumentException("Session loginUrl must not be blank");
        }
        String body = (auth.loginBodyTemplate() == null ? "" : auth.loginBodyTemplate())
                .replace("{{username}}", escapeJson(auth.username()))
                .replace("{{password}}", escapeJson(definition.secret("password")))
                .replace("{{token}}", escapeJson(definition.secret("token")));

        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(auth.loginUrl().trim()))
                .timeout(timeout)
                .header("Accept", "application/json");
        auth.loginHeaders().forEach(req::header);
        if ("GET".equalsIgnoreCase(auth.loginMethod())) {
            req.GET();
        } else {
            req.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body));
        }

        try {
            HttpResponse<String> response = httpClient.send(req.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IllegalStateException("Session login failed with HTTP " + response.statusCode());
            }
            JsonNode root = objectMapper.readTree(response.body());
            String tokenPath = (auth.loginTokenJsonPath() == null || auth.loginTokenJsonPath().isBlank())
                    ? "$.session_token"
                    : auth.loginTokenJsonPath().trim();
            String token = JsonPathExtractor.extractText(root, tokenPath);
            if (token == null || token.isBlank()) {
                throw new IllegalStateException("Session login response did not contain token at " + tokenPath);
            }
            String headerName = (auth.sessionHeaderName() == null || auth.sessionHeaderName().isBlank())
                    ? "Authorization"
                    : auth.sessionHeaderName().trim();
            String headerValue = "Authorization".equalsIgnoreCase(headerName) ? "Bearer " + token : token;
            Map<String, String> headers = new LinkedHashMap<>();
            headers.put(headerName, headerValue);

            Runnable logout = buildLogoutAction(httpClient, auth, headerName, headerValue, timeout);
            return new ResolvedAuth(headers, Map.of(), logout);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Session login interrupted", ex);
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("Session login failed: " + ex.getMessage(), ex);
        }
    }

    private Runnable buildLogoutAction(
            HttpClient httpClient, AuthConfig auth, String headerName, String headerValue, Duration timeout) {
        if (auth.logoutUrl() == null || auth.logoutUrl().isBlank()) {
            return null;
        }
        return () -> {
            try {
                HttpRequest req = HttpRequest.newBuilder(URI.create(auth.logoutUrl().trim()))
                        .timeout(timeout)
                        .header(headerName, headerValue)
                        .GET()
                        .build();
                httpClient.send(req, HttpResponse.BodyHandlers.discarding());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } catch (Exception ignored) {
                // Logout é best-effort e não deve mascarar o resultado da coleta.
            }
        };
    }

    private static String encodeForm(Map<String, String> form) {
        StringBuilder sb = new StringBuilder();
        form.forEach((key, value) -> {
            if (sb.length() > 0) {
                sb.append('&');
            }
            sb.append(URLEncoder.encode(key, StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8));
        });
        return sb.toString();
    }

    private static String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
