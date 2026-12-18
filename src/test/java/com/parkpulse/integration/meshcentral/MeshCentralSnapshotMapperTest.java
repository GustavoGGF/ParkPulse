package com.parkpulse.integration.meshcentral;

import static org.assertj.core.api.Assertions.assertThat;

import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.model.AssetSnapshot;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class MeshCentralSnapshotMapperTest {

    private final MeshCentralSnapshotMapper mapper = new MeshCentralSnapshotMapper();

    @Test
    void shouldMapOnlineEntryToNormalizedAssetSnapshot() {
        Instant lastConnect = Instant.parse("2026-12-18T15:00:00Z");
        MeshCentralNodeEntry entry = new MeshCentralNodeEntry(
                "node//1",
                "pc-fin-01",
                "PC-FIN-01.CORP.LOCAL",
                "Windows 11 Pro",
                "sn-1234",
                "aa-bb-cc-dd-ee-ff",
                true,
                lastConnect,
                "{\"_id\":\"node//1\"}");

        AssetSnapshot snapshot = mapper.toSnapshot(entry);

        assertThat(snapshot.sourceType()).isEqualTo(SourceType.MESHCENTRAL);
        assertThat(snapshot.normalizedHostname()).isEqualTo("PC-FIN-01");
        assertThat(snapshot.fqdn()).isEqualTo("pc-fin-01.corp.local");
        assertThat(snapshot.serialNumber()).isEqualTo("SN-1234");
        assertThat(snapshot.macAddress()).isEqualTo("AA:BB:CC:DD:EE:FF");
        assertThat(snapshot.operatingSystem()).isEqualTo("Windows 11 Pro");
        assertThat(snapshot.sourceStatus()).isEqualTo("ONLINE");
        assertThat(snapshot.lastSeenAt()).isEqualTo(lastConnect);
        assertThat(snapshot.rawPayload()).isEqualTo("{\"_id\":\"node//1\"}");
    }

    @Test
    void shouldMapOfflineEntryStatus() {
        MeshCentralNodeEntry entry = new MeshCentralNodeEntry(
                "node//2", "pc-hr-02", null, null, null, null, false, null, "{}");

        AssetSnapshot snapshot = mapper.toSnapshot(entry);

        assertThat(snapshot.sourceType()).isEqualTo(SourceType.MESHCENTRAL);
        assertThat(snapshot.normalizedHostname()).isEqualTo("PC-HR-02");
        assertThat(snapshot.sourceStatus()).isEqualTo("OFFLINE");
        assertThat(snapshot.lastSeenAt()).isNull();
    }
}
