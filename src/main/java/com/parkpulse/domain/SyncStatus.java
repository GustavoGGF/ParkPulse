package com.parkpulse.domain;

/** Estados possíveis de uma execução de sincronização das fontes. */
public enum SyncStatus {
    RUNNING,
    SUCCESS,
    PARTIAL_FAILURE,
    FAILED
}
