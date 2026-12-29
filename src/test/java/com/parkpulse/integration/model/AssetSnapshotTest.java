package com.parkpulse.integration.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.parkpulse.domain.SourceType;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class AssetSnapshotTest {

    @Test
    void factoryShouldNormalizeAllIdentifiersAndTrimMetadata() {
        Instant seenAt = Instant.parse("2026-12-17T15:00:00Z");

        AssetSnapshot snapshot = AssetSnapshot.of(
                SourceType.AD,
                " pc-fin-01.corp.local ",
                "PC-FIN-01.CORP.LOCAL.",
                " sn 123-abc ",
                "aa-bb-cc-dd-ee-ff",
                " Windows 11 Pro ",
                " ENABLED ",
                seenAt,
                " {\"cn\":\"pc-fin-01\"} ");

        assertThat(snapshot.sourceType()).isEqualTo(SourceType.AD);
        assertThat(snapshot.rawHostname()).isEqualTo("pc-fin-01.corp.local");
        assertThat(snapshot.normalizedHostname()).isEqualTo("PC-FIN-01");
        assertThat(snapshot.fqdn()).isEqualTo("pc-fin-01.corp.local");
        assertThat(snapshot.serialNumber()).isEqualTo("SN123-ABC");
        assertThat(snapshot.macAddress()).isEqualTo("AA:BB:CC:DD:EE:FF");
        assertThat(snapshot.operatingSystem()).isEqualTo("Windows 11 Pro");
        assertThat(snapshot.sourceStatus()).isEqualTo("ENABLED");
        assertThat(snapshot.lastSeenAt()).isEqualTo(seenAt);
        assertThat(snapshot.rawPayload()).isEqualTo("{\"cn\":\"pc-fin-01\"}");
    }

    @Test
    void factoryShouldFallbackNormalizedHostnameToFqdnWhenRawHostnameIsMissing() {
        AssetSnapshot snapshot = AssetSnapshot.of(
                SourceType.DNS,
                "   ",
                "srv-db-02.corp.local.",
                null,
                null,
                "   ",
                null,
                null,
                null);

        assertThat(snapshot.rawHostname()).isNull();
        assertThat(snapshot.normalizedHostname()).isEqualTo("SRV-DB-02");
        assertThat(snapshot.fqdn()).isEqualTo("srv-db-02.corp.local");
        assertThat(snapshot.operatingSystem()).isNull();
        assertThat(snapshot.sourceStatus()).isNull();
        assertThat(snapshot.rawPayload()).isEqualTo("{}");
    }

    @Test
    void constructorShouldRejectNullSourceType() {
        assertThatThrownBy(() -> new AssetSnapshot(
                (SourceType) null, "pc-01", "PC-01", null, null, null, null, null, null, "{}"))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("sourceType");
    }
}