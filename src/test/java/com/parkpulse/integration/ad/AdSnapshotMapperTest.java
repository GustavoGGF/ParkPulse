package com.parkpulse.integration.ad;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.model.AssetSnapshot;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class AdSnapshotMapperTest {

    private final AdSnapshotMapper mapper = new AdSnapshotMapper(new ObjectMapper());

    @Test
    void shouldMapAdComputerEntryToAssetSnapshot() {
        AdComputerEntry entry = new AdComputerEntry(
                "CN=WKSTN-042,OU=Computers,DC=corp,DC=local",
                "wkstn-042",
                "wkstn-042.corp.local",
                "Windows 11 Pro",
                "4096",
                "134129520000000000");

        AssetSnapshot snapshot = mapper.toSnapshot(entry);

        assertThat(snapshot.sourceType()).isEqualTo(SourceType.AD);
        assertThat(snapshot.normalizedHostname()).isEqualTo("WKSTN-042");
        assertThat(snapshot.fqdn()).isEqualTo("wkstn-042.corp.local");
        assertThat(snapshot.operatingSystem()).isEqualTo("Windows 11 Pro");
        assertThat(snapshot.sourceStatus()).isEqualTo("ACTIVE");
        assertThat(snapshot.lastSeenAt()).isEqualTo(Instant.parse("2026-01-15T12:00:00Z"));
        assertThat(snapshot.rawPayload()).contains("wkstn-042.corp.local");
    }

    @Test
    void shouldFallbackToDnsHostNameWhenCnIsBlank() {
        AdComputerEntry entry = new AdComputerEntry(
                "CN=SRV-01,DC=corp,DC=local",
                " ",
                "srv-01.corp.local",
                "Windows Server 2022",
                "4098",
                "0");

        AssetSnapshot snapshot = mapper.toSnapshot(entry);

        assertThat(snapshot.normalizedHostname()).isEqualTo("SRV-01");
        assertThat(snapshot.sourceStatus()).isEqualTo("DISABLED");
        assertThat(snapshot.lastSeenAt()).isNull();
    }
}
