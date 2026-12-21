package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.repository.SourceRecordRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MachineDetailServiceTest {

    @Mock
    private DivergenceDetectionService divergenceDetectionService;

    @Mock
    private SourceRecordRepository sourceRecordRepository;

    @InjectMocks
    private MachineDetailService machineDetailService;

    @Test
    void findDetailReturnsLatestRecordPerSource() {
        Instant t1 = Instant.parse("2026-12-20T10:00:00Z");
        Instant t2 = Instant.parse("2026-12-21T10:00:00Z");
        Machine machine = new Machine("PC-01", "PC-01", InactivityBand.WARNING, t1);
        MachineDivergence md = new MachineDivergence(
                machine, Set.of(SourceType.AD, SourceType.DNS), Set.of(DivergenceType.IN_AD_MISSING_GLPI));

        SourceRecord oldAd = new SourceRecord(machine, SourceType.AD, "DISABLED", t1, "{\"old\":true}", t1);
        SourceRecord newAd = new SourceRecord(machine, SourceType.AD, "ACTIVE", t2, "{\"new\":true}", t2);
        SourceRecord dns = new SourceRecord(machine, SourceType.DNS, "ACTIVE", t2, "{\"ip\":\"10.0.0.1\"}", t2);

        when(divergenceDetectionService.detectForMachine(1L)).thenReturn(Optional.of(md));
        when(sourceRecordRepository.findByMachineId(1L)).thenReturn(List.of(oldAd, newAd, dns));

        Optional<MachineDetail> result = machineDetailService.findDetail(1L);
        assertThat(result).isPresent();
        assertThat(result.get().machine()).isSameAs(machine);
        assertThat(result.get().divergences()).containsExactly(DivergenceType.IN_AD_MISSING_GLPI);
        assertThat(result.get().recordFor(SourceType.AD)).isSameAs(newAd);
        assertThat(result.get().recordFor(SourceType.DNS)).isSameAs(dns);
        assertThat(result.get().recordFor(SourceType.GLPI)).isNull();
    }

    @Test
    void findDetailReturnsEmptyWhenMachineDoesNotExist() {
        when(divergenceDetectionService.detectForMachine(99L)).thenReturn(Optional.empty());

        assertThat(machineDetailService.findDetail(99L)).isEmpty();
    }
}
