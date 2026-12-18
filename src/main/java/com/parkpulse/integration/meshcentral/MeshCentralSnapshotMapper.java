package com.parkpulse.integration.meshcentral;

import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.model.AssetSnapshot;
import org.springframework.stereotype.Component;

/** Converte registros {@link MeshCentralNodeEntry} para o contrato canônico {@link AssetSnapshot}. */
@Component
public class MeshCentralSnapshotMapper {

    /** Converte um nó do MeshCentral em {@link AssetSnapshot} com status {@code ONLINE}/{@code OFFLINE}. */
    public AssetSnapshot toSnapshot(MeshCentralNodeEntry entry) {
        String sourceStatus = entry.online() ? "ONLINE" : "OFFLINE";
        return AssetSnapshot.of(
                SourceType.MESHCENTRAL,
                entry.name(),
                entry.host(),
                entry.serialNumber(),
                entry.macAddress(),
                entry.operatingSystem(),
                sourceStatus,
                entry.lastConnect(),
                entry.rawJson());
    }
}
