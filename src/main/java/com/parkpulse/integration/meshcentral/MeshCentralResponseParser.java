package com.parkpulse.integration.meshcentral;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Faz o parsing das respostas JSON-over-WebSocket do MeshCentral em {@link MeshCentralNodeEntry}. */
@Component
public class MeshCentralResponseParser {

    private static final long MILLIS_THRESHOLD = 1_000_000_000_000L;

    private final ObjectMapper objectMapper;

    public MeshCentralResponseParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** Extrai os dispositivos gerenciados do campo {@code nodes} da resposta do MeshCentral. */
    public List<MeshCentralNodeEntry> parseNodes(String payload) {
        if (payload == null || payload.isBlank()) {
            throw new IllegalArgumentException("MeshCentral response payload must not be blank");
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalArgumentException("Invalid JSON payload from MeshCentral", ex);
        }

        JsonNode nodesNode = root.path("nodes");
        if (nodesNode.isMissingNode() || nodesNode.isNull()) {
            return List.of();
        }

        List<MeshCentralNodeEntry> entries = new ArrayList<>();
        if (nodesNode.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = nodesNode.fields();
            while (fields.hasNext()) {
                JsonNode groupNodes = fields.next().getValue();
                if (groupNodes != null && groupNodes.isArray()) {
                    for (JsonNode node : groupNodes) {
                        MeshCentralNodeEntry entry = toEntry(node);
                        if (entry != null) {
                            entries.add(entry);
                        }
                    }
                }
            }
        }
        return entries;
    }

    private MeshCentralNodeEntry toEntry(JsonNode node) {
        if (node == null || !node.isObject()) {
            return null;
        }
        String name = textOrNull(node, "name");
        String host = textOrNull(node, "host");
        if (name == null && host == null) {
            return null;
        }
        return new MeshCentralNodeEntry(
                textOrNull(node, "_id"),
                name,
                host,
                textOrNull(node, "osdesc"),
                textOrNull(node, "serial"),
                textOrNull(node, "mac"),
                resolveOnline(node),
                parseLastConnect(node.get("lastconnect")),
                node.toString());
    }

    private boolean resolveOnline(JsonNode node) {
        JsonNode connNode = node.get("conn");
        if (connNode != null && connNode.isNumber()) {
            return connNode.intValue() > 0;
        }
        JsonNode onlineNode = node.get("online");
        if (onlineNode != null && onlineNode.isBoolean()) {
            return onlineNode.booleanValue();
        }
        return false;
    }

    private Instant parseLastConnect(JsonNode value) {
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isNumber()) {
            long epoch = value.asLong();
            if (epoch <= 0) {
                return null;
            }
            return epoch >= MILLIS_THRESHOLD ? Instant.ofEpochMilli(epoch) : Instant.ofEpochSecond(epoch);
        }
        if (value.isTextual()) {
            String raw = value.asText().trim();
            if (raw.isEmpty()) {
                return null;
            }
            try {
                return Instant.parse(raw);
            } catch (DateTimeParseException ex) {
                return null;
            }
        }
        return null;
    }

    private String textOrNull(JsonNode node, String fieldName) {
        JsonNode field = node.get(fieldName);
        if (field == null || field.isNull()) {
            return null;
        }
        String value = field.asText();
        return value == null || value.isBlank() ? null : value.trim();
    }
}
