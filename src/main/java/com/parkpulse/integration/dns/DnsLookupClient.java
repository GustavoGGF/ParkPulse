package com.parkpulse.integration.dns;

import java.util.List;

/**
 * Cliente isolado para resolução DNS ({@code A}, {@code PTR}) e teste de conectividade.
 */
public interface DnsLookupClient {

    /** Executa lookup direto {@code A} para o FQDN informado usando o servidor DNS configurado. */
    List<String> lookupA(String fqdn, DnsProperties settings);

    /** Executa lookup reverso {@code PTR} para o endereço IP informado usando o servidor DNS configurado. */
    List<String> lookupPtr(String ip, DnsProperties settings);

    /** Testa a conectividade com o servidor DNS configurado. */
    DnsConnectionTestResult testConnection(DnsProperties settings);
}
