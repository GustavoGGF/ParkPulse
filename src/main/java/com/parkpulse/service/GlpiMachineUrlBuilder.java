package com.parkpulse.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.SourceRecord;
import java.net.URI;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Componente responsável por montar a URL direta do cadastro de uma máquina no GLPI
 * a partir da {@code baseUrl} configurada e do {@code id} presente no payload do registro.
 */
@Component
public class GlpiMachineUrlBuilder {

    private static final String COMPUTER_FORM_PATH = "/front/computer.form.php?id=";
    private static final String API_REST_SUFFIX = "/apirest.php";
    private static final String API_V2_SUFFIX = "/api.php";

    private final ObjectMapper objectMapper;

    public GlpiMachineUrlBuilder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * Constrói a URL web do computador no GLPI ou retorna {@code null} quando a URL base
     * for inválida/ausente ou o registro não possuir um {@code id} numérico positivo.
     */
    public String buildUrl(String configuredBaseUrl, SourceRecord glpiRecord) {
        if (glpiRecord == null) {
            return null;
        }
        String webBaseUrl = normalizeWebBaseUrl(configuredBaseUrl);
        if (webBaseUrl == null) {
            return null;
        }
        Long computerId = extractComputerId(glpiRecord.getRawPayload());
        if (computerId == null) {
            return null;
        }
        return webBaseUrl + COMPUTER_FORM_PATH + computerId;
    }

    private String normalizeWebBaseUrl(String configuredBaseUrl) {
        if (configuredBaseUrl == null || configuredBaseUrl.isBlank()) {
            return null;
        }
        String candidate = stripApiSuffix(configuredBaseUrl.trim(), API_REST_SUFFIX);
        candidate = stripApiSuffix(candidate, API_V2_SUFFIX);
        while (candidate.endsWith("/")) {
            candidate = candidate.substring(0, candidate.length() - 1);
        }
        if (candidate.isEmpty()) {
            return null;
        }
        String lower = candidate.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) {
            return null;
        }
        try {
            URI uri = URI.create(candidate);
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                return null;
            }
        } catch (IllegalArgumentException ex) {
            return null;
        }
        return candidate;
    }

    private String stripApiSuffix(String url, String suffix) {
        int index = url.toLowerCase(Locale.ROOT).indexOf(suffix);
        return index >= 0 ? url.substring(0, index) : url;
    }

    private Long extractComputerId(String rawPayload) {
        if (rawPayload == null || rawPayload.isBlank()) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(rawPayload);
            if (root == null || !root.isObject()) {
                return null;
            }
            JsonNode idNode = root.get("id");
            if (idNode == null || idNode.isNull()) {
                return null;
            }
            if (idNode.isIntegralNumber()) {
                long value = idNode.longValue();
                return value > 0 ? value : null;
            }
            if (idNode.isTextual()) {
                String text = idNode.asText().trim();
                if (text.isEmpty()) {
                    return null;
                }
                long value = Long.parseLong(text);
                return value > 0 ? value : null;
            }
            return null;
        } catch (JsonProcessingException | NumberFormatException ex) {
            return null;
        }
    }
}
