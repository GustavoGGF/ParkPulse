package com.parkpulse.integration.dns;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.model.AssetSnapshot;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Converte resultados de resolução DNS ({@link DnsLookupResult}) em {@link AssetSnapshot} canônico.
 */
@Component
public class DnsSnapshotMapper {

    private final ObjectMapper objectMapper;
    private final Clock clock;

    public DnsSnapshotMapper(ObjectMapper objectMapper, Clock clock) {
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** Converte um {@link DnsLookupResult} em {@link AssetSnapshot} com payload JSON compatível com {@code DnsPayloadIpExtractor}. */
    public AssetSnapshot toSnapshot(DnsLookupResult result) {
        String rawHostname = result.queriedHostname();
        if ((rawHostname == null || rawHostname.isBlank()) && !result.ptrHostnames().isEmpty()) {
            rawHostname = result.ptrHostnames().getFirst();
        }
        String fqdn = result.fqdn();
        if ((fqdn == null || fqdn.isBlank()) && !result.ptrHostnames().isEmpty()) {
            fqdn = result.ptrHostnames().getFirst();
        }
        Instant lastSeenAt = result.resolvedIps().isEmpty() && result.ptrHostnames().isEmpty()
                ? null
                : clock.instant();
        String rawPayload = serializePayload(result);
        return AssetSnapshot.of(
                SourceType.DNS,
                rawHostname,
                fqdn,
                null,
                null,
                null,
                result.status(),
                lastSeenAt,
                rawPayload);
    }

    private String serializePayload(DnsLookupResult result) {
        Map<String, Object> payload = new LinkedHashMap<>();
        if (!result.resolvedIps().isEmpty()) {
            payload.put("ip", result.resolvedIps().getFirst());
            payload.put("ips", result.resolvedIps());
        } else {
            payload.put("ips", result.resolvedIps());
        }
        payload.put("ptrHostnames", result.ptrHostnames());
        payload.put("orphan", result.orphan());
        payload.put("status", result.status());
        if (result.dnsTimestamp() != null) {
            payload.put("dnsTimestamp", result.dnsTimestamp().toString());
        }
        if (result.errorMessage() != null && !result.errorMessage().isBlank()) {
            payload.put("error", result.errorMessage());
        }
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            return "{}";
        }
    }
}