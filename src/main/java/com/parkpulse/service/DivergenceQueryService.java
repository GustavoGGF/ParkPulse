package com.parkpulse.service;

import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serviço responsável por ordenar e paginar consultas de divergências para a camada web. */
@Service
public class DivergenceQueryService {

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;

    private final DivergenceDetectionService divergenceDetectionService;

    public DivergenceQueryService(DivergenceDetectionService divergenceDetectionService) {
        this.divergenceDetectionService = divergenceDetectionService;
    }

    /** Retorna uma página ordenada por hostname aplicando os filtros informados. */
    @Transactional(readOnly = true)
    public DivergencePage findPage(DivergenceFilter filter, int page, int size) {
        int effectiveSize = size <= 0 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);
        List<MachineDivergence> filtered = divergenceDetectionService.findByFilter(filter).stream()
                .sorted(Comparator.comparing(
                        item -> item.machine().getHostname(), String.CASE_INSENSITIVE_ORDER))
                .toList();

        long totalElements = filtered.size();
        int totalPages = totalElements == 0 ? 0 : (int) Math.ceil((double) totalElements / effectiveSize);
        int effectivePage = totalPages == 0 ? 0 : Math.max(0, Math.min(page, totalPages - 1));

        int fromIndex = effectivePage * effectiveSize;
        int toIndex = (int) Math.min(fromIndex + effectiveSize, totalElements);
        List<MachineDivergence> pageItems = totalElements == 0 ? List.of() : filtered.subList(fromIndex, toIndex);

        return new DivergencePage(pageItems, effectivePage, effectiveSize, totalElements, totalPages);
    }
}
