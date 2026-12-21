package com.parkpulse.service;

import java.time.Instant;
import java.util.List;

/**
 * Resumo estruturado do registro DNS de uma máquina para exibição na tela de detalhes.
 *
 * @param ips endereços IP resolvidos no DNS
 * @param dnsTimestamp timestamp de criação ({@code createTimeStamp}) do registro DNS no AD
 * @param status status textual da última consulta DNS
 * @param errorMessage mensagem de erro/timeout, quando houver
 */
public record DnsRecordSummary(
        List<String> ips,
        Instant dnsTimestamp,
        String status,
        String errorMessage) {

    public DnsRecordSummary {
        ips = ips == null ? List.of() : List.copyOf(ips);
    }
}
