package com.parkpulse.integration.custom.mapping;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.parkpulse.integration.custom.FieldMappingConfig;
import com.parkpulse.integration.custom.RawAssetRecord;
import com.parkpulse.integration.model.AssetSnapshot;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Converte registros brutos de qualquer protocolo em {@link AssetSnapshot} usando {@link FieldMappingConfig}. */
@Component
public class UniversalAssetSnapshotMapper {

    private final ObjectMapper objectMapper;

    public UniversalAssetSnapshotMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** Mapeia um {@link RawAssetRecord} para {@link AssetSnapshot}, retornando vazio se filtrado ou sem identificadores. */
    public Optional<AssetSnapshot> map(String sourceKey, RawAssetRecord raw, FieldMappingConfig mapping) {
        if (raw == null) {
            return Optional.empty();
        }
        FieldMappingConfig effective = mapping != null ? mapping : FieldMappingConfig.empty();
        JsonNode jsonRoot = parseJson(raw.rawJson());

        if (!matchesFilter(raw, jsonRoot, effective)) {
            return Optional.empty();
        }

        String hostname = resolveValue(raw, jsonRoot, effective.hostnameField());
        String fqdn = resolveValue(raw, jsonRoot, effective.fqdnField());
        String serial = resolveValue(raw, jsonRoot, effective.serialNumberField());
        String mac = resolveValue(raw, jsonRoot, effective.macAddressField());

        if (isBlank(hostname) && isBlank(fqdn) && isBlank(serial) && isBlank(mac)) {
            return Optional.empty();
        }

        String os = resolveValue(raw, jsonRoot, effective.operatingSystemField());
        String rawStatus = resolveValue(raw, jsonRoot, effective.sourceStatusField());
        String normalizedStatus = normalizeStatus(rawStatus, effective.statusMapping());
        String rawLastSeen = resolveValue(raw, jsonRoot, effective.lastSeenAtField());
        Instant lastSeenAt = FlexibleTimestampParser.parse(
                rawLastSeen, effective.lastSeenAtFormat(), effective.customDatePattern(), effective.timezone());
        String externalId = resolveValue(raw, jsonRoot, effective.externalIdField());
        String payload = enrichPayloadWithExternalId(raw.rawJson(), jsonRoot, externalId);

        return Optional.of(AssetSnapshot.of(
                sourceKey, hostname, fqdn, serial, mac, os, normalizedStatus, lastSeenAt, payload));
    }

    private boolean matchesFilter(RawAssetRecord raw, JsonNode jsonRoot, FieldMappingConfig mapping) {
        if (isBlank(mapping.filterField()) || isBlank(mapping.filterEqualsValue())) {
            return true;
        }
        String actual = resolveValue(raw, jsonRoot, mapping.filterField());
        return actual != null && actual.equalsIgnoreCase(mapping.filterEqualsValue().trim());
    }

    private String resolveValue(RawAssetRecord raw, JsonNode jsonRoot, String path) {
        if (isBlank(path)) {
            return null;
        }
        String key = path.trim();
        Object direct = raw.fields().get(key);
        if (direct != null) {
            String text = direct.toString().trim();
            return text.isEmpty() ? null : text;
        }
        for (Map.Entry<String, Object> entry : raw.fields().entrySet()) {
            if (entry.getKey().equalsIgnoreCase(key) && entry.getValue() != null) {
                String text = entry.getValue().toString().trim();
                return text.isEmpty() ? null : text;
            }
        }
        String extracted = JsonPathExtractor.extractText(jsonRoot, key);
        return isBlank(extracted) ? null : extracted.trim();
    }

    private String normalizeStatus(String rawStatus, Map<String, String> statusMapping) {
        if (isBlank(rawStatus)) {
            return null;
        }
        if (statusMapping == null || statusMapping.isEmpty()) {
            return rawStatus;
        }
        String direct = statusMapping.get(rawStatus);
        if (direct != null && !direct.isBlank()) {
            return direct.trim();
        }
        for (Map.Entry<String, String> entry : statusMapping.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(rawStatus) && entry.getValue() != null && !entry.getValue().isBlank()) {
                return entry.getValue().trim();
            }
        }
        return rawStatus;
    }

    private String enrichPayloadWithExternalId(String rawJson, JsonNode jsonRoot, String externalId) {
        if (isBlank(externalId) || !(jsonRoot instanceof ObjectNode objectNode)) {
            return rawJson;
        }
        if (!objectNode.has("externalId")) {
            objectNode.put("externalId", externalId);
            try {
                return objectMapper.writeValueAsString(objectNode);
            } catch (Exception ignored) {
                return rawJson;
            }
        }
        return rawJson;
    }

    private JsonNode parseJson(String rawJson) {
        if (isBlank(rawJson)) {
            return null;
        }
        try {
            return objectMapper.readTree(rawJson);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
