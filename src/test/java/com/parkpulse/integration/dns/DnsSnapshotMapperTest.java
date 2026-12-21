package com.parkpulse.integration.dns;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.service.DnsPayloadIpExtractor;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DnsSnapshotMapperTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-18T12:00:00Z");

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final DnsSnapshotMapper mapper = new DnsSnapshotMapper(
            objectMapper, Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
    private final DnsPayloadIpExtractor ipExtractor = new DnsPayloadIpExtractor(objectMapper);

    @Test
    void mapsResolvedResultAndKeepsCompatibilityWithDnsPayloadIpExtractor() {
        DnsLookupResult result = new DnsLookupResult(
                "ws-01",
                "ws-01.corp.local",
                List.of("10.0.0.15", "10.0.0.16"),
                List.of("ws-01.corp.local"),
                false,
                "RESOLVED",
                null);

        AssetSnapshot snapshot = mapper.toSnapshot(result);

        assertThat(snapshot.sourceType()).isEqualTo(SourceType.DNS);
        assertThat(snapshot.normalizedHostname()).isEqualTo("WS-01");
        assertThat(snapshot.fqdn()).isEqualTo("ws-01.corp.local");
        assertThat(snapshot.sourceStatus()).isEqualTo("RESOLVED");
        assertThat(snapshot.lastSeenAt()).isEqualTo(FIXED_NOW);
        Set<String> extractedIps = ipExtractor.extractIps(snapshot.rawPayload());
        assertThat(extractedIps).containsExactlyInAnyOrder("10.0.0.15", "10.0.0.16");
    }

    @Test
    void mapsNotFoundResultWithNullLastSeenAt() {
        DnsLookupResult result = new DnsLookupResult(
                "ws-ghost",
                "ws-ghost.corp.local",
                List.of(),
                List.of(),
                false,
                "NOT_FOUND",
                null);

        AssetSnapshot snapshot = mapper.toSnapshot(result);

        assertThat(snapshot.lastSeenAt()).isNull();
        assertThat(snapshot.sourceStatus()).isEqualTo("NOT_FOUND");
        assertThat(ipExtractor.extractIps(snapshot.rawPayload())).isEmpty();
    }

    @Test
    void mapsOrphanPtrResultUsingPtrHostnameWhenQueriedHostnameIsMissing() {
        DnsLookupResult result = new DnsLookupResult(
                null,
                null,
                List.of("192.168.1.99"),
                List.of("rogue-pc.corp.local"),
                true,
                "ORPHAN_PTR",
                null);

        AssetSnapshot snapshot = mapper.toSnapshot(result);

        assertThat(snapshot.normalizedHostname()).isEqualTo("ROGUE-PC");
        assertThat(snapshot.fqdn()).isEqualTo("rogue-pc.corp.local");
        assertThat(snapshot.sourceStatus()).isEqualTo("ORPHAN_PTR");
        assertThat(snapshot.rawPayload()).contains("\"orphan\":true");
    }

    @Test
    void includesErrorInPayloadWhenPresent() {
        DnsLookupResult result = new DnsLookupResult(
                "ws-err",
                "ws-err.corp.local",
                List.of(),
                List.of(),
                false,
                "TIMEOUT",
                "DNS timeout");

        AssetSnapshot snapshot = mapper.toSnapshot(result);

        assertThat(snapshot.rawPayload()).contains("\"error\":\"DNS timeout\"");
    }

    @Test
    void includesDnsTimestampInPayloadWhenPresent() {
        Instant ts = Instant.parse("2026-12-08T13:51:00Z");
        DnsLookupResult result = new DnsLookupResult(
                "ws-ts",
                "ws-ts.corp.local",
                List.of("10.1.1.25"),
                List.of("ws-ts.corp.local"),
                false,
                "RESOLVED",
                null,
                ts);

        AssetSnapshot snapshot = mapper.toSnapshot(result);

        assertThat(snapshot.rawPayload()).contains("\"dnsTimestamp\":\"2026-12-08T13:51:00Z\"");
    }
}