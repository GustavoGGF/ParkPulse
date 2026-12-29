package com.parkpulse.integration.custom;

import java.util.Map;

/** Mapeamento configurável de campos da fonte externa para o contrato canônico {@code AssetSnapshot}. */
public record FieldMappingConfig(
        String itemsPath,
        String hostnameField,
        String fqdnField,
        String serialNumberField,
        String macAddressField,
        String operatingSystemField,
        String sourceStatusField,
        String lastSeenAtField,
        String externalIdField,
        String lastSeenAtFormat,
        String customDatePattern,
        String timezone,
        Map<String, String> statusMapping,
        String filterField,
        String filterEqualsValue) {

    public FieldMappingConfig {
        lastSeenAtFormat = (lastSeenAtFormat == null || lastSeenAtFormat.isBlank())
                ? "ISO_8601"
                : lastSeenAtFormat.trim().toUpperCase();
        timezone = (timezone == null || timezone.isBlank()) ? "UTC" : timezone.trim();
        statusMapping = statusMapping == null ? Map.of() : Map.copyOf(statusMapping);
    }

    public static FieldMappingConfig empty() {
        return new FieldMappingConfig(
                "$", "hostname", "fqdn", "serialNumber", "macAddress",
                "operatingSystem", "status", "lastSeenAt", "id",
                "ISO_8601", "", "UTC", Map.of(), "", "");
    }
}
