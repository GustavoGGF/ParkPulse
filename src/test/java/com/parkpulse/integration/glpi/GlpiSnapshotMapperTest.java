package com.parkpulse.integration.glpi;

import static org.assertj.core.api.Assertions.assertThat;

import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.model.AssetSnapshot;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class GlpiSnapshotMapperTest {

    private final GlpiSnapshotMapper mapper = new GlpiSnapshotMapper();

    @Test
    void shouldMapActiveComputerUsingLastInventoryUpdate() {
        GlpiComputerEntry entry = new GlpiComputerEntry(
                10L, "pc-fin-01.corp.local", "sn-1234", false,
                "2026-12-18 09:00:00", "2026-12-17 08:00:00", "{\"id\":10}");

        AssetSnapshot snapshot = mapper.toSnapshot(entry);

        assertThat(snapshot.sourceType()).isEqualTo(SourceType.GLPI);
        assertThat(snapshot.normalizedHostname()).isEqualTo("PC-FIN-01");
        assertThat(snapshot.serialNumber()).isEqualTo("SN-1234");
        assertThat(snapshot.sourceStatus()).isEqualTo("ACTIVE");
        assertThat(snapshot.lastSeenAt()).isEqualTo(Instant.parse("2026-12-18T09:00:00Z"));
        assertThat(snapshot.rawPayload()).isEqualTo("{\"id\":10}");
    }

    @Test
    void shouldFallbackToDateModAndMarkDeleted() {
        GlpiComputerEntry entry = new GlpiComputerEntry(
                11L, "pc-old-02", null, true,
                null, "2026-12-10 12:00:00", "{\"id\":11}");

        AssetSnapshot snapshot = mapper.toSnapshot(entry);

        assertThat(snapshot.normalizedHostname()).isEqualTo("PC-OLD-02");
        assertThat(snapshot.sourceStatus()).isEqualTo("DELETED");
        assertThat(snapshot.lastSeenAt()).isEqualTo(Instant.parse("2026-12-10T12:00:00Z"));
    }
}