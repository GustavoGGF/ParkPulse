package com.parkpulse.integration.ad;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.model.AssetSnapshot;
import java.time.Instant;
import org.springframework.stereotype.Component;

/**
 * Converte entradas {@link AdComputerEntry} coletadas do Active Directory em {@link AssetSnapshot}.
 */
@Component
public class AdSnapshotMapper {

    private final ObjectMapper objectMapper;

    public AdSnapshotMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** Converte um registro de computador do AD para o contrato canônico {@link AssetSnapshot}. */
    public AssetSnapshot toSnapshot(AdComputerEntry entry) {
        String rawHostname = (entry.cn() != null && !entry.cn().isBlank())
                ? entry.cn()
                : entry.dnsHostName();
        String status = AdAccountStatusResolver.resolve(entry.userAccountControl());
        Instant lastSeenAt = AdFileTimeConverter.toInstant(entry.lastLogonTimestamp());
        String rawPayload = serializePayload(entry);
        return AssetSnapshot.of(
                SourceType.AD,
                rawHostname,
                entry.dnsHostName(),
                null,
                null,
                entry.operatingSystem(),
                status,
                lastSeenAt,
                rawPayload);
    }

    private String serializePayload(AdComputerEntry entry) {
        try {
            return objectMapper.writeValueAsString(entry);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize AD entry payload", ex);
        }
    }
}
