package com.parkpulse.integration.glpi;

import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.model.AssetSnapshot;
import java.time.Instant;
import org.springframework.stereotype.Component;

/**
 * Converte registros {@link GlpiComputerEntry} coletados do GLPI no contrato canônico {@link AssetSnapshot}.
 */
@Component
public class GlpiSnapshotMapper {

    /** Converte um computador do GLPI para {@link AssetSnapshot}. */
    public AssetSnapshot toSnapshot(GlpiComputerEntry entry) {
        Instant lastSeenAt = GlpiTimestampParser.parse(entry.lastInventoryUpdate());
        if (lastSeenAt == null) {
            lastSeenAt = GlpiTimestampParser.parse(entry.dateMod());
        }
        String sourceStatus = entry.deleted() ? "DELETED" : "ACTIVE";
        return AssetSnapshot.of(
                SourceType.GLPI,
                entry.name(),
                null,
                entry.serial(),
                null,
                null,
                sourceStatus,
                lastSeenAt,
                entry.rawJson());
    }
}