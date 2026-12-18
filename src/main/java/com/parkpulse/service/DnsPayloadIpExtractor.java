package com.parkpulse.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Extrator de endereços IP a partir do payload JSON bruto de registros DNS. */
@Component
public class DnsPayloadIpExtractor {

    private static final List<String> SINGLE_IP_FIELDS = List.of("ip", "ipAddress", "address");
    private static final List<String> ARRAY_IP_FIELDS = List.of("ips", "addresses");

    private final ObjectMapper objectMapper;

    public DnsPayloadIpExtractor(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** Extrai e normaliza os endereços IP presentes no payload JSON de um registro DNS. */
    public Set<String> extractIps(String rawPayload) {
        if (rawPayload == null || rawPayload.isBlank()) {
            return Set.of();
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(rawPayload);
        } catch (JsonProcessingException ex) {
            return Set.of();
        }
        if (root == null || !root.isObject()) {
            return Set.of();
        }
        Set<String> ips = new LinkedHashSet<>();
        for (String field : SINGLE_IP_FIELDS) {
            addIfTextual(root.get(field), ips);
        }
        for (String field : ARRAY_IP_FIELDS) {
            JsonNode arrayNode = root.get(field);
            if (arrayNode != null && arrayNode.isArray()) {
                for (JsonNode element : arrayNode) {
                    addIfTextual(element, ips);
                }
            }
        }
        return Set.copyOf(ips);
    }

    private void addIfTextual(JsonNode node, Set<String> target) {
        if (node != null && node.isTextual()) {
            String normalized = node.asText().trim().toLowerCase(Locale.ROOT);
            if (!normalized.isEmpty()) {
                target.add(normalized);
            }
        }
    }
}
