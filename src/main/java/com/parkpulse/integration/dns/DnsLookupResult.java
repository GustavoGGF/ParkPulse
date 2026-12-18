package com.parkpulse.integration.dns;

import java.util.List;

/**
 * Resultado consolidado de resolução DNS (direta {@code A} e reversa {@code PTR}) para um ativo.
 *
 * @param queriedHostname hostname consultado
 * @param fqdn FQDN utilizado na consulta
 * @param resolvedIps endereços IPv4 retornados pelo lookup {@code A}
 * @param ptrHostnames hostnames retornados pelo lookup reverso {@code PTR}
 * @param orphan indica possível registro órfão ou divergência entre {@code A} e {@code PTR}
 * @param status status textual da consulta ({@code RESOLVED}, {@code NOT_FOUND}, {@code TIMEOUT}, {@code ORPHAN_PTR}, {@code ERROR})
 * @param errorMessage mensagem de erro ou timeout, quando aplicável
 */
public record DnsLookupResult(
        String queriedHostname,
        String fqdn,
        List<String> resolvedIps,
        List<String> ptrHostnames,
        boolean orphan,
        String status,
        String errorMessage) {

    public DnsLookupResult {
        resolvedIps = resolvedIps == null ? List.of() : List.copyOf(resolvedIps);
        ptrHostnames = ptrHostnames == null ? List.of() : List.copyOf(ptrHostnames);
    }
}
