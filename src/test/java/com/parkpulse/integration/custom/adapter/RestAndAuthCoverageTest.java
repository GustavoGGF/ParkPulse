package com.parkpulse.integration.custom.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import tools.jackson.databind.ObjectMapper;
import com.parkpulse.domain.CustomConnectorAuthType;
import com.parkpulse.domain.CustomConnectorCategory;
import com.parkpulse.domain.CustomConnectorProtocol;
import com.parkpulse.integration.custom.AuthConfig;
import com.parkpulse.integration.custom.CustomConnectorDefinition;
import com.parkpulse.integration.custom.FieldMappingConfig;
import com.parkpulse.integration.custom.LdapProtocolConfig;
import com.parkpulse.integration.custom.RawAssetRecord;
import com.parkpulse.integration.custom.RestProtocolConfig;
import com.parkpulse.integration.custom.SqlProtocolConfig;
import com.parkpulse.integration.custom.WebSocketProtocolConfig;
import com.parkpulse.service.ReconciliationPolicy;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class RestAndAuthCoverageTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final RestAuthResolver authResolver = new RestAuthResolver(objectMapper);
    private final RestCustomConnectorAdapter restAdapter = new RestCustomConnectorAdapter(objectMapper, authResolver);

    @Test
    void restAuthResolverShouldCoverAllAuthModes() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/token", ex -> {
            byte[] resp = "{\"access_token\":\"oauth-tok\"}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, resp.length);
            ex.getResponseBody().write(resp);
            ex.close();
        });
        server.createContext("/token-err", ex -> {
            ex.sendResponseHeaders(401, -1);
            ex.close();
        });
        server.createContext("/token-empty", ex -> {
            byte[] resp = "{}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, resp.length);
            ex.getResponseBody().write(resp);
            ex.close();
        });
        server.createContext("/login-get", ex -> {
            byte[] resp = "{\"session_token\":\"sess-get\"}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, resp.length);
            ex.getResponseBody().write(resp);
            ex.close();
        });
        server.createContext("/login-fail", ex -> {
            ex.sendResponseHeaders(403, -1);
            ex.close();
        });
        server.start();
        try {
            String base = "http://127.0.0.1:" + server.getAddress().getPort();
            HttpClient client = HttpClient.newHttpClient();

            assertThat(authResolver.resolve(defWithAuth(CustomConnectorAuthType.NONE, AuthConfig.empty(), Map.of()), client).headers()).isEmpty();
            assertThat(authResolver.resolve(defWithAuth(CustomConnectorAuthType.BASIC,
                    new AuthConfig("u", "", "HEADER", "", "", "", "BODY", "", "POST", Map.of(), "", "", "", "", ""),
                    Map.of("password", "p")), client).headers()).containsKey("Authorization");
            assertThat(authResolver.resolve(defWithAuth(CustomConnectorAuthType.BEARER_TOKEN,
                    AuthConfig.empty(), Map.of("token", "t1")), client).headers()).containsEntry("Authorization", "Bearer t1");
            assertThat(authResolver.resolve(defWithAuth(CustomConnectorAuthType.API_KEY,
                    new AuthConfig("", "X-Key", "HEADER", "", "", "", "BODY", "", "POST", Map.of(), "", "", "", "", ""),
                    Map.of("apiKeyValue", "k1")), client).headers()).containsEntry("X-Key", "k1");
            assertThat(authResolver.resolve(defWithAuth(CustomConnectorAuthType.API_KEY,
                    new AuthConfig("", "api_key", "QUERY_PARAM", "", "", "", "BODY", "", "POST", Map.of(), "", "", "", "", ""),
                    Map.of("apiKeyValue", "k2")), client).queryParams()).containsEntry("api_key", "k2");

            assertThat(authResolver.resolve(defWithAuth(CustomConnectorAuthType.OAUTH2_CLIENT_CREDENTIALS,
                    new AuthConfig("", "", "HEADER", base + "/token", "cid", "api", "BODY", "", "POST", Map.of(), "", "", "", "", ""),
                    Map.of("clientSecret", "sec")), client).headers()).containsEntry("Authorization", "Bearer oauth-tok");
            assertThat(authResolver.resolve(defWithAuth(CustomConnectorAuthType.OAUTH2_PASSWORD,
                    new AuthConfig("usr", "", "HEADER", base + "/token", "cid", "", "BASIC_HEADER", "", "POST", Map.of(), "", "", "", "", ""),
                    Map.of("clientSecret", "sec", "oauthPassword", "pwd")), client).headers()).containsEntry("Authorization", "Bearer oauth-tok");

            try (RestAuthResolver.ResolvedAuth session = authResolver.resolve(defWithAuth(CustomConnectorAuthType.SESSION_LOGIN,
                    new AuthConfig("usr", "", "HEADER", "", "", "", "BODY", base + "/login-get", "GET",
                            Map.of("X-Test", "1"), "", "", "", "", ""),
                    Map.of("password", "p")), client)) {
                assertThat(session.headers()).containsEntry("Authorization", "Bearer sess-get");
            }

            assertThatThrownBy(() -> authResolver.resolve(defWithAuth(CustomConnectorAuthType.OAUTH2_CLIENT_CREDENTIALS,
                    new AuthConfig("", "", "HEADER", "", "cid", "", "BODY", "", "POST", Map.of(), "", "", "", "", ""), Map.of()), client))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> authResolver.resolve(defWithAuth(CustomConnectorAuthType.OAUTH2_CLIENT_CREDENTIALS,
                    new AuthConfig("", "", "HEADER", base + "/token-err", "cid", "", "BODY", "", "POST", Map.of(), "", "", "", "", ""), Map.of()), client))
                    .isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> authResolver.resolve(defWithAuth(CustomConnectorAuthType.OAUTH2_CLIENT_CREDENTIALS,
                    new AuthConfig("", "", "HEADER", base + "/token-empty", "cid", "", "BODY", "", "POST", Map.of(), "", "", "", "", ""), Map.of()), client))
                    .isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> authResolver.resolve(defWithAuth(CustomConnectorAuthType.SESSION_LOGIN,
                    new AuthConfig("", "", "HEADER", "", "", "", "BODY", "", "POST", Map.of(), "", "", "", "", ""), Map.of()), client))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> authResolver.resolve(defWithAuth(CustomConnectorAuthType.SESSION_LOGIN,
                    new AuthConfig("", "", "HEADER", "", "", "", "BODY", base + "/login-fail", "POST", Map.of(), "", "", "", "", ""), Map.of()), client))
                    .isInstanceOf(IllegalStateException.class);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void restAdapterShouldCoverOffsetCursorNextUrlPostAndErrors() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        AtomicInteger portRef = new AtomicInteger(0);
        server.createContext("/offset", ex -> {
            String q = ex.getRequestURI().getQuery();
            String json = (q != null && q.contains("offset=2"))
                    ? "{\"items\":[{\"hostname\":\"PC-OFF-3\"}]}"
                    : "{\"items\":[{\"hostname\":\"PC-OFF-1\"},{\"hostname\":\"PC-OFF-2\"}]}";
            sendJson(ex, 200, json);
        });
        server.createContext("/cursor", ex -> {
            String hdr = ex.getRequestHeaders().getFirst("X-Cursor");
            String json = "next1".equals(hdr)
                    ? "{\"items\":[{\"hostname\":\"PC-CUR-2\"}],\"next\":\"\"}"
                    : "{\"items\":[{\"hostname\":\"PC-CUR-1\"}],\"next\":\"next1\"}";
            sendJson(ex, 200, json);
        });
        server.createContext("/nexturl", ex -> {
            String path = ex.getRequestURI().getPath();
            if (path.endsWith("2")) {
                sendJson(ex, 200, "{\"items\":[{\"hostname\":\"PC-N-2\"}]}");
            } else {
                String next = "http://127.0.0.1:" + portRef.get() + "/nexturl2?page=2&tag=ok";
                ex.getResponseHeaders().add("Link", "<" + next + ">; rel=\"next\"");
                sendJson(ex, 200, "{\"items\":[{\"hostname\":\"PC-N-1\"}]}");
            }
        });
        server.createContext("/nexturl2", ex -> sendJson(ex, 200, "{\"items\":[{\"hostname\":\"PC-N-2\"}]}"));
        server.createContext("/nexturl-evil", ex -> {
            ex.getResponseHeaders().add("Link", "<http://169.254.169.254/latest/meta-data/>; rel=\"next\"");
            sendJson(ex, 200, "{\"items\":[{\"hostname\":\"PC-N-1\"}]}");
        });
        server.createContext("/nexturl-ctrl", ex -> {
            ex.getResponseHeaders().add("Link", "<http://127.0.0.1:" + portRef.get() + "/nexturl2?x=1%0A2>; rel=\"next\"");
            sendJson(ex, 200, "{\"items\":[{\"hostname\":\"PC-N-1\"}]}");
        });
        server.createContext("/search", ex -> sendJson(ex, 200, "{\"items\":[{\"hostname\":\"PC-POST-1\"}]}"));
        server.createContext("/err", ex -> sendJson(ex, 500, "{}"));
        server.start();
        portRef.set(server.getAddress().getPort());
        try {
            String base = "http://127.0.0.1:" + portRef.get();
            FieldMappingConfig map = new FieldMappingConfig("$.items", "hostname", "", "", "", "", "", "", "", "ISO_8601", "", "UTC", Map.of(), "", "");

            List<RawAssetRecord> off = restAdapter.fetchRecords(restDef(base + "/", "offset", "GET", "OFFSET_LIMIT", "offset", "limit", "", "", false, "", 2, 5, map, false), 0);
            assertThat(off).hasSize(3);

            List<RawAssetRecord> cur = restAdapter.fetchRecords(restDef(base, "/cursor", "GET", "CURSOR", "", "limit", "$.next", "X-Cursor", true, "", 2, 5, map, false), 0);
            assertThat(cur).hasSize(2);

            List<RawAssetRecord> nxt = restAdapter.fetchRecords(restDef(base, "/nexturl", "GET", "NEXT_URL", "", "", "", "", false, "", 2, 5, map, false), 0);
            assertThat(nxt).hasSize(2);

            assertThatThrownBy(() -> restAdapter.fetchRecords(restDef(base, "/nexturl-evil", "GET", "NEXT_URL", "", "", "", "", false, "", 2, 5, map, false), 0))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("origin");

            assertThatThrownBy(() -> restAdapter.fetchRecords(restDef("http://169.254.169.254", "/latest/meta-data", "GET", "NONE", "", "", "", "", false, "", 10, 1, map, false), 0))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("not allowed");
            assertThatThrownBy(() -> restAdapter.fetchRecords(restDef("http://[fe80::1]", "/api", "GET", "NONE", "", "", "", "", false, "", 10, 1, map, false), 0))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("not allowed");
            assertThatThrownBy(() -> restAdapter.fetchRecords(restDef("http://224.0.0.1", "/api", "GET", "NONE", "", "", "", "", false, "", 10, 1, map, false), 0))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("not allowed");
            assertThatThrownBy(() -> restAdapter.fetchRecords(restDef("http://127.0.0.1:" + portRef.get(), "/api#frag", "GET", "NONE", "", "", "", "", false, "", 10, 1, map, false), 0))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("fragment");

            assertThatThrownBy(() -> restAdapter.fetchRecords(restDef("http://user:pass@127.0.0.1:" + portRef.get(), "/offset", "GET", "NONE", "", "", "", "", false, "", 10, 1, map, false), 0))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("user info");

            List<RawAssetRecord> post = restAdapter.fetchRecords(restDef(base, "/search", "POST", "NONE", "", "", "", "", false, "", 10, 1, map, true), 1);
            assertThat(post).hasSize(1);

            assertThatThrownBy(() -> restAdapter.fetchRecords(restDef(base, "/err", "GET", "NONE", "", "", "", "", false, "", 10, 1, map, false), 0))
                    .isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> restAdapter.fetchRecords(restDef("ftp://bad", "", "GET", "NONE", "", "", "", "", false, "", 10, 1, map, false), 0))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(CustomTlsHelper.createTrustAllSslContext()).isNotNull();
        } finally {
            server.stop(0);
        }
    }

    private static void sendJson(com.sun.net.httpserver.HttpExchange ex, int status, String json) throws java.io.IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        ex.sendResponseHeaders(status, bytes.length);
        ex.getResponseBody().write(bytes);
        ex.close();
    }

    private static CustomConnectorDefinition defWithAuth(
            CustomConnectorAuthType type, AuthConfig auth, Map<String, String> secrets) {
        return new CustomConnectorDefinition(1L, "TEST", "Test", CustomConnectorCategory.OTHER, true,
                CustomConnectorProtocol.REST, type, 2000, 2000, false,
                RestProtocolConfig.empty(), LdapProtocolConfig.empty(), SqlProtocolConfig.empty(),
                WebSocketProtocolConfig.empty(), auth, FieldMappingConfig.empty(), secrets, true, ReconciliationPolicy.DEFAULT);
    }

    private static CustomConnectorDefinition restDef(
            String baseUrl, String path, String method, String pagination, String offsetParam, String sizeParam,
            String cursorPath, String cursorParam, boolean cursorInHeader, String nextUrlPath,
            int pageSize, int maxPages, FieldMappingConfig map, boolean trustAll) {
        return new CustomConnectorDefinition(1L, "TEST", "Test", CustomConnectorCategory.OTHER, true,
                CustomConnectorProtocol.REST, CustomConnectorAuthType.NONE, 2000, 2000, trustAll,
                new RestProtocolConfig(baseUrl, path, method, Map.of("q", "1"), Map.of("X-H", "v"), "{}",
                        pagination, "page", sizeParam, 1, offsetParam, cursorPath, cursorParam, cursorInHeader, nextUrlPath, pageSize, maxPages),
                LdapProtocolConfig.empty(), SqlProtocolConfig.empty(), WebSocketProtocolConfig.empty(),
                AuthConfig.empty(), map, Map.of(), true, ReconciliationPolicy.DEFAULT);
    }
}
