package com.parkpulse.integration.custom.mapping;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.integration.custom.FieldMappingConfig;
import com.parkpulse.integration.custom.RawAssetRecord;
import com.parkpulse.integration.model.AssetSnapshot;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CustomMappingTests {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final UniversalAssetSnapshotMapper mapper = new UniversalAssetSnapshotMapper(objectMapper);

    @Test
    void jsonPathExtractorShouldResolveNestedObjectsAndArrays() throws Exception {
        JsonNode root = objectMapper.readTree("""
                {"data":{"items":[{"name":"PC-01","nics":[{"mac":"aa-bb-cc-dd-ee-ff"}]}]}}
                """);
        List<JsonNode> items = JsonPathExtractor.extractArray(root, "$.data.items");
        assertThat(items).hasSize(1);
        assertThat(JsonPathExtractor.extractText(items.get(0), "$.name")).isEqualTo("PC-01");
        assertThat(JsonPathExtractor.extractText(items.get(0), "nics[0].mac")).isEqualTo("aa-bb-cc-dd-ee-ff");
        assertThat(JsonPathExtractor.extractText(items.get(0), "$.missing")).isNull();
        assertThat(JsonPathExtractor.extractText(items.get(0), "nics[99].mac")).isNull();
        assertThat(JsonPathExtractor.extractText(items.get(0), "nics[abc].mac")).isNull();
    }

    @Test
    void flexibleTimestampParserShouldHandleSupportedFormats() {
        assertThat(FlexibleTimestampParser.parse("2026-12-29T10:00:00Z", "ISO_8601", null, "UTC"))
                .isEqualTo(Instant.parse("2026-12-29T10:00:00Z"));
        assertThat(FlexibleTimestampParser.parse("1700000000", "EPOCH_SECONDS", null, "UTC"))
                .isEqualTo(Instant.ofEpochSecond(1700000000L));
        assertThat(FlexibleTimestampParser.parse("1700000000000", "EPOCH_MILLIS", null, "UTC"))
                .isEqualTo(Instant.ofEpochMilli(1700000000000L));
        assertThat(FlexibleTimestampParser.parse("20261229101530.0Z", "LDAP_GENERALIZED_TIME", null, "UTC"))
                .isEqualTo(Instant.parse("2026-12-29T10:15:30Z"));
        assertThat(FlexibleTimestampParser.parse("29/12/2026 10:15:00", "CUSTOM", "dd/MM/yyyy HH:mm:ss", "UTC"))
                .isEqualTo(Instant.parse("2026-12-29T10:15:00Z"));
        assertThat(FlexibleTimestampParser.parse("invalid", "EPOCH_SECONDS", null, "UTC")).isNull();
        assertThat(FlexibleTimestampParser.parse("   ", "ISO_8601", null, "UTC")).isNull();
    }

    @Test
    void universalMapperShouldNormalizeStatusFilterAndEnrichExternalId() {
        FieldMappingConfig config = new FieldMappingConfig(
                "$.items", "host", "fqdn", "serial", "mac", "os", "online",
                "last_seen", "agent_id", "ISO_8601", "", "UTC",
                Map.of("true", "ACTIVE", "false", "INACTIVE"),
                "type", "workstation");

        RawAssetRecord matching = new RawAssetRecord(
                Map.of(),
                """
                {"agent_id":"AG-42","host":"pc-fin-01.corp.local","fqdn":"pc-fin-01.corp.local",
                 "serial":"SN123","mac":"aa-bb-cc-dd-ee-ff","os":"Windows 11",
                 "online":true,"last_seen":"2026-12-29T09:00:00Z","type":"workstation"}
                """);
        Optional<AssetSnapshot> result = mapper.map("CROWDSTRIKE", matching, config);
        assertThat(result).isPresent();
        AssetSnapshot snap = result.get();
        assertThat(snap.sourceKey()).isEqualTo("CROWDSTRIKE");
        assertThat(snap.sourceType()).isNull();
        assertThat(snap.normalizedHostname()).isEqualTo("PC-FIN-01");
        assertThat(snap.macAddress()).isEqualTo("AA:BB:CC:DD:EE:FF");
        assertThat(snap.sourceStatus()).isEqualTo("ACTIVE");
        assertThat(snap.rawPayload()).contains("\"externalId\":\"AG-42\"");

        RawAssetRecord filteredOut = new RawAssetRecord(Map.of(), "{\"host\":\"srv-01\",\"type\":\"server\"}");
        assertThat(mapper.map("CROWDSTRIKE", filteredOut, config)).isEmpty();

        RawAssetRecord noIdentity = new RawAssetRecord(Map.of(), "{\"type\":\"workstation\",\"os\":\"Linux\"}");
        assertThat(mapper.map("CROWDSTRIKE", noIdentity, config)).isEmpty();
    }
}
