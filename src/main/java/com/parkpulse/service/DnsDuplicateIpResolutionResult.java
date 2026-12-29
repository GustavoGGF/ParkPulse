package com.parkpulse.service;

import java.util.List;

/** Resultado consolidado da ação de resolução global de IPs duplicados no DNS. */
public record DnsDuplicateIpResolutionResult(
        boolean winrmConfigured,
        int duplicateIpsFound,
        int resolvedIpsCount,
        int removedRecordsCount,
        List<String> manualReviewIps,
        List<String> failedEntries) {

    /** Cria resultado padrão quando o conector DNS via WinRM não está habilitado ou configurado. */
    public static DnsDuplicateIpResolutionResult winrmNotConfigured() {
        return new DnsDuplicateIpResolutionResult(false, 0, 0, 0, List.of(), List.of());
    }

    /** Indica se há IPs que exigem revisão manual (empate ou ausência de timestamp). */
    public boolean hasManualReview() {
        return manualReviewIps != null && !manualReviewIps.isEmpty();
    }

    /** Indica se ocorreram falhas ao remover registros no servidor DNS via WinRM. */
    public boolean hasFailures() {
        return failedEntries != null && !failedEntries.isEmpty();
    }

    /** Retorna mensagem resumida em português para exibição no feedback da interface. */
    public String summaryMessage() {
        if (!winrmConfigured) {
            return "A resolução de IPs duplicados exige o conector DNS via WinRM habilitado e configurado.";
        }
        if (duplicateIpsFound == 0) {
            return "Nenhum IP duplicado no DNS foi encontrado.";
        }
        return "IPs duplicados encontrados: " + duplicateIpsFound
                + " | IPs resolvidos: " + resolvedIpsCount
                + " | Registros antigos removidos: " + removedRecordsCount + ".";
    }
}
