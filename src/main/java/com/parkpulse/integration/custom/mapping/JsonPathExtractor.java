package com.parkpulse.integration.custom.mapping;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.List;

/** Extrator leve de caminhos estilo JSONPath ({@code $.data.items[0].name} ou {@code data.items}) sobre {@link JsonNode}. */
public final class JsonPathExtractor {

    private JsonPathExtractor() {
    }

    /** Navega até o nó indicado pelo caminho ou retorna {@code null} se inexistente. */
    public static JsonNode extractNode(JsonNode root, String path) {
        if (root == null || root.isMissingNode() || root.isNull()) {
            return null;
        }
        if (path == null || path.isBlank() || "$".equals(path.trim())) {
            return root;
        }
        String normalized = path.trim();
        if (normalized.startsWith("$.")) {
            normalized = normalized.substring(2);
        } else if (normalized.startsWith("$")) {
            normalized = normalized.substring(1);
        }
        if (normalized.isEmpty()) {
            return root;
        }
        JsonNode current = root;
        for (String segment : normalized.split("\\.")) {
            if (current == null || current.isNull() || current.isMissingNode()) {
                return null;
            }
            if (segment.isEmpty()) {
                continue;
            }
            int bracketStart = segment.indexOf('[');
            if (bracketStart >= 0 && segment.endsWith("]")) {
                String fieldName = segment.substring(0, bracketStart);
                String indexText = segment.substring(bracketStart + 1, segment.length() - 1);
                if (!fieldName.isEmpty()) {
                    current = current.get(fieldName);
                    if (current == null) {
                        return null;
                    }
                }
                if ("*".equals(indexText)) {
                    return current;
                }
                try {
                    int idx = Integer.parseInt(indexText);
                    current = (current.isArray() && idx >= 0 && idx < current.size()) ? current.get(idx) : null;
                } catch (NumberFormatException ex) {
                    return null;
                }
            } else {
                current = current.get(segment);
            }
        }
        return (current == null || current.isMissingNode() || current.isNull()) ? null : current;
    }

    /** Extrai o valor textual de um nó (primeiro elemento quando array). */
    public static String extractText(JsonNode root, String path) {
        JsonNode node = extractNode(root, path);
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isArray()) {
            if (node.isEmpty()) {
                return null;
            }
            JsonNode first = node.get(0);
            return (first == null || first.isNull() || first.isContainerNode()) ? null : first.asText();
        }
        return node.isContainerNode() ? node.toString() : node.asText();
    }

    /** Extrai uma lista de itens JSON a partir do caminho informado. */
    public static List<JsonNode> extractArray(JsonNode root, String itemsPath) {
        JsonNode target = extractNode(root, itemsPath);
        if (target == null || target.isNull()) {
            return List.of();
        }
        List<JsonNode> items = new ArrayList<>();
        if (target.isArray()) {
            target.forEach(items::add);
        } else if (target.isObject()) {
            items.add(target);
        }
        return items;
    }
}
