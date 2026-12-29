package com.parkpulse.service;

import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.SourceType;
import java.util.Locale;

/** Critérios opcionais de filtro para consultas de divergências. */
public record DivergenceFilter(
        DivergenceType divergenceType,
        InactivityBand inactivityBand,
        SourceType sourceType,
        String sourceKey,
        String hostnameQuery) {

    /** Construtor de compatibilidade sem busca por hostname nem chave customizada. */
    public DivergenceFilter(
            DivergenceType divergenceType, InactivityBand inactivityBand, SourceType sourceType) {
        this(divergenceType, inactivityBand, sourceType, sourceType != null ? sourceType.name() : null, null);
    }

    /** Construtor de compatibilidade com {@link SourceType} e busca por hostname. */
    public DivergenceFilter(
            DivergenceType divergenceType,
            InactivityBand inactivityBand,
            SourceType sourceType,
            String hostnameQuery) {
        this(
                divergenceType,
                inactivityBand,
                sourceType,
                sourceType != null ? sourceType.name() : null,
                hostnameQuery);
    }

    public DivergenceFilter {
        sourceKey = (sourceKey == null || sourceKey.isBlank())
                ? (sourceType != null ? sourceType.name() : null)
                : sourceKey.trim().toUpperCase(Locale.ROOT);
        if (sourceType == null && sourceKey != null) {
            sourceType = SourceType.fromKeyOrNull(sourceKey);
        }
    }

    /** Cria um filtro vazio sem restrições aplicadas. */
    public static DivergenceFilter empty() {
        return new DivergenceFilter(null, null, null, null, null);
    }
}
