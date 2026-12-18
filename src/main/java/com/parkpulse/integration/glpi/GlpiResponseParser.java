package com.parkpulse.integration.glpi;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Faz o parsing das respostas JSON da REST API do GLPI ({@code initSession}, OAuth2 e {@code /Computer}).
 */
@Component
public class GlpiResponseParser {

    private final ObjectMapper objectMapper;

    public GlpiResponseParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** Extrai o {@code session_token} da resposta JSON de {@code initSession}. */
    public String extractSessionToken(String json) {
        return extractRequiredField(json, "session_token", "initSession");
    }

    /** Extrai o {@code access_token} da resposta JSON OAuth2 ({@code /api.php/token}). */
    public String extractAccessToken(String json) {
        return extractRequiredField(json, "access_token", "OAuth2 token");
    }

    private String extractRequiredField(String json, String field, String context) {
        if (json == null || json.isBlank()) {
            throw new IllegalStateException("GLPI " + context + " returned empty response");
        }
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode valueNode = root.path(field);
            if (valueNode.isMissingNode() || valueNode.isNull() || valueNode.asText().isBlank()) {
                throw new IllegalStateException("GLPI " + context + " response missing " + field);
            }
            return valueNode.asText().trim();
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to parse GLPI " + context + " response", ex);
        }
    }

    /** Converte o array JSON retornado por {@code /Computer} em lista de {@link GlpiComputerEntry}. */
    public List<GlpiComputerEntry> parseComputers(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode arrayNode = (root.isObject() && root.has("data") && root.get("data").isArray())
                    ? root.get("data")
                    : root;
            if (!arrayNode.isArray()) {
                throw new IllegalStateException("Expected JSON array from GLPI /Computer endpoint");
            }
            List<GlpiComputerEntry> entries = new ArrayList<>(arrayNode.size());
            for (JsonNode node : arrayNode) {
                entries.add(toEntry(node));
            }
            return entries;
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to parse GLPI /Computer response", ex);
        }
    }

    private GlpiComputerEntry toEntry(JsonNode node) {
        Long id = node.hasNonNull("id") ? node.get("id").asLong() : null;
        String name = textOrNull(node, "name");
        String serial = textOrNull(node, "serial");
        boolean deleted = parseDeleted(node.get("is_deleted"));
        String lastInventoryUpdate = textOrNull(node, "last_inventory_update");
        String dateMod = textOrNull(node, "date_mod");
        return new GlpiComputerEntry(id, name, serial, deleted, lastInventoryUpdate, dateMod, node.toString());
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode child = node.get(field);
        if (child == null || child.isNull()) {
            return null;
        }
        String text = child.asText();
        return text.isBlank() ? null : text;
    }

    private static boolean parseDeleted(JsonNode deletedNode) {
        if (deletedNode == null || deletedNode.isNull()) {
            return false;
        }
        if (deletedNode.isBoolean()) {
            return deletedNode.asBoolean();
        }
        return deletedNode.asInt(0) == 1 || "true".equalsIgnoreCase(deletedNode.asText());
    }
}