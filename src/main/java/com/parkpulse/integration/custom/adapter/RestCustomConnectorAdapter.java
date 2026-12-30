package com.parkpulse.integration.custom.adapter;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.parkpulse.domain.CustomConnectorProtocol;
import com.parkpulse.integration.custom.CustomConnectorAdapter;
import com.parkpulse.integration.custom.CustomConnectorDefinition;
import com.parkpulse.integration.custom.RawAssetRecord;
import com.parkpulse.integration.custom.RestProtocolConfig;
import com.parkpulse.integration.custom.mapping.JsonPathExtractor;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Adapter HTTP/HTTPS REST JSON com paginação configurável e múltiplos modos de autenticação. */
@Component
public class RestCustomConnectorAdapter implements CustomConnectorAdapter {

    private static final int MAX_RESPONSE_BYTES = 10 * 1024 * 1024;
    private static final Pattern LINK_NEXT_PATTERN = Pattern.compile("<([^>]+)>;\\s*rel=\"?next\"?", Pattern.CASE_INSENSITIVE);

    private final ObjectMapper objectMapper;
    private final RestAuthResolver authResolver;

    public RestCustomConnectorAdapter(ObjectMapper objectMapper, RestAuthResolver authResolver) {
        this.objectMapper = objectMapper;
        this.authResolver = authResolver;
    }

    @Override
    public CustomConnectorProtocol protocol() {
        return CustomConnectorProtocol.REST;
    }

    /** Coleta itens JSON da API REST respeitando paginação, timeouts e limite de amostra. */
    @Override
    public List<RawAssetRecord> fetchRecords(CustomConnectorDefinition definition, int maxItemsOverride) {
        RestProtocolConfig config = definition.restConfig() != null ? definition.restConfig() : RestProtocolConfig.empty();
        String baseTarget = buildTargetUrl(config.baseUrl(), config.endpointPath());
        URI baseUri = validateHttpUri(baseTarget);

        HttpClient client = buildHttpClient(definition);
        List<RawAssetRecord> collected = new ArrayList<>();
        String itemsPath = definition.mappingConfig().itemsPath();
        int pageLimit = maxItemsOverride > 0 ? 1 : config.maxPages();

        try (RestAuthResolver.ResolvedAuth auth = authResolver.resolve(definition, client)) {
            int page = config.startPage();
            int offset = 0;
            String cursor = null;
            URI nextUri = baseUri;

            for (int pageIndex = 0; pageIndex < pageLimit; pageIndex++) {
                Map<String, String> query = new LinkedHashMap<>(config.queryParams());
                query.putAll(auth.queryParams());
                Map<String, String> headers = new LinkedHashMap<>(config.headers());
                headers.putAll(auth.headers());

                URI requestUri = nextUri;
                if (pageIndex == 0 || !"NEXT_URL".equalsIgnoreCase(config.paginationType())) {
                    requestUri = URI.create(applyPagination(baseTarget, config, query, headers, page, offset, cursor));
                }

                HttpRequest request = buildRequest(requestUri, baseUri, config, headers, definition.readTimeoutMs());
                HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    throw new IllegalStateException("REST connector returned HTTP " + response.statusCode());
                }
                byte[] bodyBytes = response.body();
                if (bodyBytes.length > MAX_RESPONSE_BYTES) {
                    throw new IllegalStateException("REST response exceeded 10 MB safety limit");
                }
                String body = new String(bodyBytes, StandardCharsets.UTF_8);
                JsonNode root = objectMapper.readTree(body);
                List<JsonNode> items = JsonPathExtractor.extractArray(root, itemsPath);
                if (items.isEmpty()) {
                    break;
                }
                for (JsonNode item : items) {
                    collected.add(new RawAssetRecord(Map.of(), item.toString()));
                    if (maxItemsOverride > 0 && collected.size() >= maxItemsOverride) {
                        return collected;
                    }
                }
                if ("NONE".equalsIgnoreCase(config.paginationType())) {
                    break;
                }
                if ("PAGE_NUMBER".equalsIgnoreCase(config.paginationType())) {
                    if (items.size() < config.pageSize()) {
                        break;
                    }
                    page++;
                } else if ("OFFSET_LIMIT".equalsIgnoreCase(config.paginationType())) {
                    if (items.size() < config.pageSize()) {
                        break;
                    }
                    offset += items.size();
                } else if ("CURSOR".equalsIgnoreCase(config.paginationType())) {
                    cursor = JsonPathExtractor.extractText(root, config.cursorPath());
                    if (cursor == null || cursor.isBlank()) {
                        break;
                    }
                } else if ("NEXT_URL".equalsIgnoreCase(config.paginationType())) {
                    String nextUrl = resolveNextUrl(root, config.nextUrlPath(), response);
                    if (nextUrl == null || nextUrl.isBlank()) {
                        break;
                    }
                    nextUri = resolveAndValidateSameOriginNextUrl(nextUrl, baseUri);
                } else {
                    break;
                }
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("REST connector interrupted", ex);
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("REST connector failed: " + ex.getMessage(), ex);
        }
        return collected;
    }

    private String applyPagination(
            String baseTarget,
            RestProtocolConfig config,
            Map<String, String> query,
            Map<String, String> headers,
            int page,
            int offset,
            String cursor) {
        String pagination = config.paginationType();
        if ("PAGE_NUMBER".equalsIgnoreCase(pagination)) {
            if (notBlank(config.pageParam())) {
                query.put(config.pageParam(), String.valueOf(page));
            }
            if (notBlank(config.sizeParam())) {
                query.put(config.sizeParam(), String.valueOf(config.pageSize()));
            }
        } else if ("OFFSET_LIMIT".equalsIgnoreCase(pagination)) {
            if (notBlank(config.offsetParam())) {
                query.put(config.offsetParam(), String.valueOf(offset));
            }
            if (notBlank(config.sizeParam())) {
                query.put(config.sizeParam(), String.valueOf(config.pageSize()));
            }
        } else if ("CURSOR".equalsIgnoreCase(pagination) && notBlank(cursor) && notBlank(config.cursorParam())) {
            if (config.cursorInHeader()) {
                headers.put(config.cursorParam(), cursor);
            } else {
                query.put(config.cursorParam(), cursor);
            }
        }
        return appendQueryParams(baseTarget, query);
    }

    private String resolveNextUrl(JsonNode root, String nextUrlPath, HttpResponse<byte[]> response) {
        if (notBlank(nextUrlPath)) {
            String fromBody = JsonPathExtractor.extractText(root, nextUrlPath);
            if (notBlank(fromBody)) {
                return fromBody;
            }
        }
        return response.headers().firstValue("Link")
                .map(LINK_NEXT_PATTERN::matcher)
                .filter(Matcher::find)
                .map(m -> m.group(1))
                .orElse(null);
    }

    private HttpClient buildHttpClient(CustomConnectorDefinition definition) {
        HttpClient.Builder builder = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(500, definition.connectTimeoutMs())))
                .followRedirects(HttpClient.Redirect.NEVER);
        if (definition.trustAllCerts()) {
            builder.sslContext(CustomTlsHelper.createTrustAllSslContext());
        }
        return builder.build();
    }

    private HttpRequest buildRequest(
            URI requestUri, URI baseUri, RestProtocolConfig config, Map<String, String> headers, int readTimeoutMs) {
        assertSameOrigin(requestUri, baseUri);
        HttpRequest.Builder req = HttpRequest.newBuilder(requestUri)
                .timeout(Duration.ofMillis(Math.max(500, readTimeoutMs)))
                .header("Accept", "application/json");
        headers.forEach(req::header);
        if ("POST".equalsIgnoreCase(config.httpMethod())) {
            String body = config.requestBody() == null ? "" : config.requestBody();
            req.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body));
        } else {
            req.GET();
        }
        return req.build();
    }

    private static String buildTargetUrl(String baseUrl, String endpointPath) {
        if (!notBlank(baseUrl)) {
            throw new IllegalArgumentException("REST baseUrl must not be blank");
        }
        String base = baseUrl.trim();
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        String path = endpointPath == null ? "" : endpointPath.trim();
        if (path.isEmpty()) {
            return base;
        }
        return path.startsWith("/") ? base + path : base + "/" + path;
    }

    private static URI validateHttpUri(String url) {
        URI uri = URI.create(url);
        String scheme = uri.getScheme();
        if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException("Only http and https URLs are allowed for REST connectors");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("REST URL must include a valid host");
        }
        if (uri.getUserInfo() != null) {
            throw new IllegalArgumentException("REST URL must not contain user info");
        }
        if (uri.getFragment() != null) {
            throw new IllegalArgumentException("REST URL must not contain fragment");
        }
        int port = uri.getPort();
        if (port != -1 && (port < 1 || port > 65535)) {
            throw new IllegalArgumentException("REST URL port is invalid: " + port);
        }
        String normalizedHost = host.toLowerCase(Locale.ROOT);
        if (isDisallowedHost(normalizedHost)) {
            throw new IllegalArgumentException("REST URL host is not allowed: " + host);
        }
        String path = uri.getPath();
        if (path != null && containsControlChar(path)) {
            throw new IllegalArgumentException("REST URL path contains invalid control characters");
        }
        String query = uri.getRawQuery();
        if (query != null && containsControlChar(query)) {
            throw new IllegalArgumentException("REST URL query contains invalid control characters");
        }
        return uri;
    }

    private static URI resolveAndValidateSameOriginNextUrl(String rawNextUrl, URI baseUri) {
        URI resolved = baseUri.resolve(rawNextUrl.trim()).normalize();
        assertSameOrigin(resolved, baseUri);
        if (resolved.getUserInfo() != null) {
            throw new IllegalArgumentException("Pagination nextUrl must not contain user info");
        }
        String path = resolved.getPath();
        if (path != null && (path.contains("..") || containsControlChar(path))) {
            throw new IllegalArgumentException("Pagination nextUrl path is not allowed");
        }
        String rawQuery = resolved.getRawQuery();
        if (rawQuery != null && containsControlChar(rawQuery)) {
            throw new IllegalArgumentException("Pagination nextUrl query contains invalid control characters");
        }
        String sanitizedQuery = reencodeQuery(rawQuery);
        try {
            return new URI(
                    baseUri.getScheme(),
                    null,
                    baseUri.getHost(),
                    baseUri.getPort(),
                    path,
                    sanitizedQuery,
                    null);
        } catch (URISyntaxException ex) {
            throw new IllegalArgumentException("Invalid pagination nextUrl: " + rawNextUrl, ex);
        }
    }

    private static void assertSameOrigin(URI candidate, URI baseUri) {
        String scheme = candidate.getScheme();
        if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException("Only http and https URLs are allowed for REST connectors");
        }
        String candidateHost = candidate.getHost();
        if (candidateHost == null
                || !baseUri.getScheme().equalsIgnoreCase(scheme)
                || !baseUri.getHost().equalsIgnoreCase(candidateHost)
                || effectivePort(baseUri) != effectivePort(candidate)) {
            throw new IllegalArgumentException("Pagination nextUrl must match the configured connector origin");
        }
    }

    private static String reencodeQuery(String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        String[] pairs = rawQuery.split("&");
        for (int i = 0; i < pairs.length; i++) {
            String pair = pairs[i];
            if (pair.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('&');
            }
            int eq = pair.indexOf('=');
            if (eq < 0) {
                String key = URLDecoder.decode(pair, StandardCharsets.UTF_8);
                sb.append(URLEncoder.encode(key, StandardCharsets.UTF_8));
            } else {
                String key = URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8);
                String value = URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8);
                sb.append(URLEncoder.encode(key, StandardCharsets.UTF_8))
                        .append('=')
                        .append(URLEncoder.encode(value, StandardCharsets.UTF_8));
            }
        }
        return sb.length() == 0 ? null : sb.toString();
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
            // Unresolvable internal/test hostnames already passed URI syntax validation.
        }
        return false;
    }

    private static int effectivePort(URI uri) {
        if (uri.getPort() != -1) {
            return uri.getPort();
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    private static String appendQueryParams(String url, Map<String, String> query) {
        if (query.isEmpty()) {
            return url;
        }
        StringBuilder sb = new StringBuilder(url);
        sb.append(url.contains("?") ? '&' : '?');
        boolean first = true;
        for (Map.Entry<String, String> entry : query.entrySet()) {
            if (!first) {
                sb.append('&');
            }
            first = false;
            sb.append(URLEncoder.encode(entry.getKey(), StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(entry.getValue() == null ? "" : entry.getValue(), StandardCharsets.UTF_8));
        }
        return sb.toString();
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
