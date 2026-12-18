package com.parkpulse.integration.meshcentral;

import java.time.Instant;

/** Representa um dispositivo gerenciado retornado pela API JSON-over-WebSocket do MeshCentral. */
public record MeshCentralNodeEntry(
        String nodeId,
        String name,
        String host,
        String operatingSystem,
        String serialNumber,
        String macAddress,
        boolean online,
        Instant lastConnect,
        String rawJson) {
}
