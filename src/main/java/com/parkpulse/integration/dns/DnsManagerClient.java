package com.parkpulse.integration.dns;

import java.util.List;
import java.util.Map;

/**
 * Contrato de consulta direta ao serviço DNS Manager do Domain Controller (via WinRM/PowerShell).
 */
public interface DnsManagerClient {

    /**
     * Busca todos os registros {@code A} da zona configurada e retorna um mapa indexado pelo
     * hostname curto em minúsculas.
     */
    Map<String, List<DnsManagerRecord>> fetchZoneARecords(DnsProperties settings);

    /**
     * Busca os registros {@code A} de um único hostname na zona configurada.
     */
    List<DnsManagerRecord> fetchHostARecords(String hostname, DnsProperties settings);

    /**
     * Testa a conectividade WinRM e a leitura da zona configurada no DNS Manager.
     */
    DnsConnectionTestResult testConnection(DnsProperties settings);

    /**
     * Remove um registro {@code A} específico (hostname + IPv4) na zona configurada do DNS Manager.
     */
    void removeHostARecord(String hostname, String ipAddress, DnsProperties settings);
}
