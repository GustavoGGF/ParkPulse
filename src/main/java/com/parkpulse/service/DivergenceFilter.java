package com.parkpulse.service;

import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.SourceType;

/** Critérios opcionais de filtro para consultas de divergências. */
public record DivergenceFilter(
        DivergenceType divergenceType,
        InactivityBand inactivityBand,
        SourceType sourceType,
        String hostnameQuery) {

    /** Construtor de compatibilidade sem busca por hostname. */
    public DivergenceFilter(
            DivergenceType divergenceType, InactivityBand inactivityBand, SourceType sourceType) {
        this(divergenceType, inactivityBand, sourceType, null);
    }

    /** Cria um filtro vazio sem restrições aplicadas. */
    public static DivergenceFilter empty() {
        return new DivergenceFilter(null, null, null, null);
    }
}