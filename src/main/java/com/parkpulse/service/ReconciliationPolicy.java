package com.parkpulse.service;

/** Política de reconciliação aplicada por conector durante a ingestão de snapshots. */
public record ReconciliationPolicy(boolean createMachineIfNotFound, boolean contributeToInactivity) {

    /** Política padrão: cria máquinas ausentes e contribui para o cálculo de inatividade. */
    public static final ReconciliationPolicy DEFAULT = new ReconciliationPolicy(true, true);
}
