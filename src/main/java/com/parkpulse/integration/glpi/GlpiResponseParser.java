package com.parkpulse.integration.glpi;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Faz o parsing das respostas JSON da REST API do GLPI ({@code initSession} e {@code /Computer}).
 */
@Component
public class GlpiResponseParser {

    private final ObjectMapper objectMapper;

    public GlpiResponseParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** Extrai o {@code session_token} da resposta JSON de {@code initSession}. */
    public String extractSessionToken(String json) {
        if (json == null || json.isBlank()) {
            throw new IllegalStateException("GLPI initSession returned empty response");
        }
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode tokenNode = root.path("session_token");
            if (tokenNode.isMissingNode() || tokenNode.isNull() || tokenNode.asText().isBlank()) {
                throw new IllegalStateException("GLPI initSession response missing session_token");
            }
            return tokenNode.asText().trim();
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to parse GLPI initSession response", ex);
        }
    }

    /** Converte o array JSON retornado por {@code /Computer} em lista de {@link GlpiComputerEntry}. */
    public List<GlpiComputerEntry> parseComputers(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(json);
            if (!root.isArray()) {
                throw new IllegalStateException("Expected JSON array from GLPI /Computer endpoint");
            }
            List<GlpiComputerEntry> entries = new ArrayList<>(root.size());
            for (JsonNode node : root) {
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