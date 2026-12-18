package com.parkpulse.service;

import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceType;
import java.util.Set;

/** Resultado consolidado da avaliação de divergências de uma máquina. */
public record MachineDivergence(
        Machine machine, Set<SourceType> presentSources, Set<DivergenceType> divergences) {

    public MachineDivergence {
        presentSources = presentSources == null ? Set.of() : Set.copyOf(presentSources);
        divergences = divergences == null ? Set.of() : Set.copyOf(divergences);
    }
}
