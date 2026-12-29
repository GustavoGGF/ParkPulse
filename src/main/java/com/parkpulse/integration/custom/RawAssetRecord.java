package com.parkpulse.integration.custom;

import java.util.Map;

/** Registro bruto coletado por um adapter de conector customizado antes da normalização. */
public record RawAssetRecord(Map<String, Object> fields, String rawJson) {

    public RawAssetRecord {
        fields = fields == null ? Map.of() : Map.copyOf(fields);
        rawJson = (rawJson == null || rawJson.isBlank()) ? "{}" : rawJson;
    }
}
