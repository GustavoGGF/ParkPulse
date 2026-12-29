package com.parkpulse.service;

import com.parkpulse.domain.DivergenceType;

/** Divergência parametrizada gerada por um conector customizado específico. */
public record CustomConnectorDivergence(DivergenceType type, String sourceKey, String displayName) {
}
