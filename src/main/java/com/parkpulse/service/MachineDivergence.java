package com.parkpulse.service;

import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceType;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Resultado consolidado da avaliação de divergências de uma máquina. */
public record MachineDivergence(
        Machine machine,
        Set<SourceType> presentSources,
        Set<String> presentSourceKeys,
        Set<DivergenceType> divergences,
        List<CustomConnectorDivergence> customDivergences) {

    /** Construtor de compatibilidade para avaliações baseadas apenas em {@link SourceType}. */
    public MachineDivergence(
            Machine machine, Set<SourceType> presentSources, Set<DivergenceType> divergences) {
        this(
                machine,
                presentSources,
                presentSources == null
                        ? Set.of()
                        : presentSources.stream().map(SourceType::name).collect(Collectors.toUnmodifiableSet()),
                divergences,
                List.of());
    }

    public MachineDivergence {
        presentSources = presentSources == null ? Set.of() : Set.copyOf(presentSources);
        presentSourceKeys = presentSourceKeys == null ? Set.of() : Set.copyOf(presentSourceKeys);
        divergences = divergences == null ? Set.of() : Set.copyOf(divergences);
        customDivergences = customDivergences == null ? List.of() : List.copyOf(customDivergences);
    }
}
