package com.parkpulse.integration.dns;

import java.time.Instant;

/**
 * Registro DNS do tipo {@code A} coletado diretamente do DNS Manager do Domain Controller.
 *
 * @param hostName nome do host registrado na zona DNS
 * @param ipv4Address endereço IPv4 associado ao registro
 * @param timestamp data/hora de registro dinâmico no DNS Manager ({@code null} para registros estáticos)
 */
public record DnsManagerRecord(
        String hostName,
        String ipv4Address,
        Instant timestamp) {
}
