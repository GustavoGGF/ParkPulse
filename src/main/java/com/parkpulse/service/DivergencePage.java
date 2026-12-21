package com.parkpulse.service;

import java.util.List;

/** Página imutável de resultados de divergências para exibição tabular. */
public record DivergencePage(
        List<MachineDivergence> items, int page, int size, long totalElements, int totalPages) {

    public DivergencePage {
        items = items == null ? List.of() : List.copyOf(items);
    }

    /** Indica se existe uma página anterior disponível. */
    public boolean hasPrevious() {
        return page > 0;
    }

    /** Indica se existe uma próxima página disponível. */
    public boolean hasNext() {
        return page + 1 < totalPages;
    }

    /** Retorna o índice (1-based) do primeiro item da página atual. */
    public long startItem() {
        return totalElements == 0 ? 0 : (long) page * size + 1;
    }

    /** Retorna o índice (1-based) do último item da página atual. */
    public long endItem() {
        return Math.min(totalElements, (long) (page + 1) * size);
    }
}
