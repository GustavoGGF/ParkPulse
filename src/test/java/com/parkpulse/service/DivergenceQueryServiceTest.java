package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceType;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DivergenceQueryServiceTest {

    @Mock
    private DivergenceDetectionService divergenceDetectionService;

    @InjectMocks
    private DivergenceQueryService divergenceQueryService;

    @Test
    void findPageSortsByHostnameAndPaginates() {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        MachineDivergence pcC = entry("PC-C", now);
        MachineDivergence pcA = entry("pc-a", now);
        MachineDivergence pcB = entry("PC-B", now);
        DivergenceFilter filter = DivergenceFilter.empty();
        when(divergenceDetectionService.findByFilter(filter)).thenReturn(List.of(pcC, pcA, pcB));

        DivergencePage first = divergenceQueryService.findPage(filter, 0, 2);
        assertThat(first.items()).extracting(i -> i.machine().getHostname()).containsExactly("pc-a", "PC-B");
        assertThat(first.totalElements()).isEqualTo(3);
        assertThat(first.totalPages()).isEqualTo(2);
        assertThat(first.hasPrevious()).isFalse();
        assertThat(first.hasNext()).isTrue();
        assertThat(first.startItem()).isEqualTo(1);
        assertThat(first.endItem()).isEqualTo(2);

        DivergencePage second = divergenceQueryService.findPage(filter, 5, 2);
        assertThat(second.page()).isEqualTo(1);
        assertThat(second.items()).extracting(i -> i.machine().getHostname()).containsExactly("PC-C");
        assertThat(second.hasPrevious()).isTrue();
        assertThat(second.hasNext()).isFalse();
        assertThat(second.startItem()).isEqualTo(3);
        assertThat(second.endItem()).isEqualTo(3);
    }

    @Test
    void findPageHandlesEmptyResultsAndDefaultSize() {
        DivergenceFilter filter = DivergenceFilter.empty();
        when(divergenceDetectionService.findByFilter(filter)).thenReturn(List.of());

        DivergencePage page = divergenceQueryService.findPage(filter, -1, 0);
        assertThat(page.items()).isEmpty();
        assertThat(page.page()).isZero();
        assertThat(page.size()).isEqualTo(20);
        assertThat(page.totalElements()).isZero();
        assertThat(page.totalPages()).isZero();
        assertThat(page.startItem()).isZero();
        assertThat(page.endItem()).isZero();
    }

    @Test
    void findPageClampsMaxPageSize() {
        DivergenceFilter filter = DivergenceFilter.empty();
        when(divergenceDetectionService.findByFilter(filter)).thenReturn(List.of());

        DivergencePage page = divergenceQueryService.findPage(filter, 0, 500);
        assertThat(page.size()).isEqualTo(100);
    }

    private MachineDivergence entry(String hostname, Instant now) {
        Machine machine = new Machine(hostname.toUpperCase(), hostname, InactivityBand.ACTIVE, now);
        return new MachineDivergence(machine, Set.of(SourceType.AD), Set.of(DivergenceType.IN_AD_MISSING_GLPI));
    }
}
