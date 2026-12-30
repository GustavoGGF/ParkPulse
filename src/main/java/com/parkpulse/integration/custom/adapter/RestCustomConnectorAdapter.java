package com.parkpulse.integration.custom.adapter;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.parkpulse.domain.CustomConnectorProtocol;
import com.parkpulse.integration.custom.CustomConnectorAdapter;
import com.parkpulse.integration.custom.CustomConnectorDefinition;
import com.parkpulse.integration.custom.RawAssetRecord;
import com.parkpulse.integration.custom.RestProtocolConfig;
import com.parkpulse.integration.custom.mapping.JsonPathExtractor;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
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
        validateHttpUri(baseTarget);
        URI baseUri = URI.create(baseTarget);

        HttpClient client = buildHttpClient(definition);
        List<RawAssetRecord> collected = new ArrayList<>();
        String itemsPath = definition.mappingConfig().itemsPath();
        int pageLimit = maxItemsOverride > 0 ? 1 : config.maxPages();

        try (RestAuthResolver.ResolvedAuth auth = authResolver.resolve(definition, client)) {
            int page = config.startPage();
            int offset = 0;
            String cursor = null;
            String nextUrl = baseTarget;

            for (int pageIndex = 0; pageIndex < pageLimit; pageIndex++) {
                Map<String, String> query = new LinkedHashMap<>(config.queryParams());
                query.putAll(auth.queryParams());
                Map<String, String> headers = new LinkedHashMap<>(config.headers());
                headers.putAll(auth.headers());

                String url = nextUrl;
                if (pageIndex == 0 || !"NEXT_URL".equalsIgnoreCase(config.paginationType())) {
                    url = applyPagination(baseTarget, config, query, headers, page, offset, cursor);
                }

                HttpRequest request = buildRequest(url, config, headers, definition.readTimeoutMs());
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
                    nextUrl = resolveNextUrl(root, config.nextUrlPath(), response);
                    if (nextUrl == null || nextUrl.isBlank()) {
                        break;
                    }
                    nextUrl = resolveAndValidateSameOriginNextUrl(nextUrl, baseUri);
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
                .followRedirects(HttpClient.Redirect.NORMAL);
        if (definition.trustAllCerts()) {
            builder.sslContext(CustomTlsHelper.createTrustAllSslContext());
        }
        return builder.build();
    }

    private HttpRequest buildRequest(
            String url, RestProtocolConfig config, Map<String, String> headers, int readTimeoutMs) {
        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create(url))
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

    private static void validateHttpUri(String url) {
        URI uri = URI.create(url);
        String scheme = uri.getScheme();
        if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException("Only http and https URLs are allowed for REST connectors");
        }
    }

    private static String resolveAndValidateSameOriginNextUrl(String rawNextUrl, URI baseUri) {
        URI resolved = baseUri.resolve(rawNextUrl.trim());
        String scheme = resolved.getScheme();
        if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException("Only http and https URLs are allowed for REST connectors");
        }
        String resolvedHost = resolved.getHost();
        if (resolvedHost == null
                || !baseUri.getScheme().equalsIgnoreCase(scheme)
                || !baseUri.getHost().equalsIgnoreCase(resolvedHost)
                || effectivePort(baseUri) != effectivePort(resolved)) {
            throw new IllegalArgumentException("Pagination nextUrl must match the configured connector origin");
        }
        try {
            return new URI(
                    baseUri.getScheme(),
                    null,
                    baseUri.getHost(),
                    baseUri.getPort(),
                    resolved.getPath(),
                    resolved.getQuery(),
                    null).toString();
        } catch (URISyntaxException ex) {
            throw new IllegalArgumentException("Invalid pagination nextUrl: " + rawNextUrl, ex);
        }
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
