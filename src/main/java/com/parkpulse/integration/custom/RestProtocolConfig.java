package com.parkpulse.integration.custom;

import java.util.Map;

/** Configurações específicas do protocolo REST / HTTP(S) JSON. */
public record RestProtocolConfig(
        String baseUrl,
        String endpointPath,
        String httpMethod,
        Map<String, String> queryParams,
        Map<String, String> headers,
        String requestBody,
        String paginationType,
        String pageParam,
        String sizeParam,
        int startPage,
        String offsetParam,
        String cursorPath,
        String cursorParam,
        boolean cursorInHeader,
        String nextUrlPath,
        int pageSize,
        int maxPages) {

    public RestProtocolConfig {
        httpMethod = (httpMethod == null || httpMethod.isBlank()) ? "GET" : httpMethod.trim().toUpperCase();
        queryParams = queryParams == null ? Map.of() : Map.copyOf(queryParams);
        headers = headers == null ? Map.of() : Map.copyOf(headers);
        paginationType = (paginationType == null || paginationType.isBlank())
                ? "NONE"
                : paginationType.trim().toUpperCase();
        startPage = startPage < 0 ? 1 : startPage;
        pageSize = pageSize <= 0 ? 100 : Math.min(pageSize, 1000);
        maxPages = maxPages <= 0 ? 50 : Math.min(maxPages, 500);
    }

    public static RestProtocolConfig empty() {
        return new RestProtocolConfig(
                "", "", "GET", Map.of(), Map.of(), "", "NONE",
                "page", "size", 1, "offset", "", "cursor", false, "", 100, 50);
    }
}
