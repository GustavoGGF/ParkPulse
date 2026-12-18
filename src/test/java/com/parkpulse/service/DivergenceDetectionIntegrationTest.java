package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.repository.SourceRecordRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("test")
class DivergenceDetectionIntegrationTest {

    @Autowired
    private DivergenceDetectionService divergenceDetectionService;

    @Autowired
    private MachineRepository machineRepository;

    @Autowired
    private SourceRecordRepository sourceRecordRepository;

    @BeforeEach
    @AfterEach
    void cleanUp() {
        sourceRecordRepository.deleteAll();
        machineRepository.deleteAll();
    }

    @Test
    void shouldDetectAndFilterDivergencesFromPersistedRecords() {
        Instant now = Instant.now();
        Machine m1 = machineRepository.save(new Machine("PC-INT-01", "PC-INT-01", InactivityBand.ACTIVE, now));
        Machine m2 = machineRepository.save(new Machine("PC-INT-02", "PC-INT-02", InactivityBand.CRITICAL, now));

        sourceRecordRepository.save(new SourceRecord(m1, SourceType.AD, "ACTIVE", now, "{}", now));
        sourceRecordRepository.save(new SourceRecord(m1, SourceType.DNS, "ACTIVE", now, "{\"ip\":\"172.16.0.10\"}", now));

        sourceRecordRepository.save(new SourceRecord(
                m2, SourceType.DNS, "ACTIVE", now.minus(95, ChronoUnit.DAYS), "{\"ip\":\"172.16.0.10\"}", now));

        List<MachineDivergence> duplicates = divergenceDetectionService.findByFilter(
                new DivergenceFilter(DivergenceType.DNS_DUPLICATE_IP, null, null));
        assertThat(duplicates).hasSize(2);

        List<MachineDivergence> staleCritical = divergenceDetectionService.findByFilter(
                new DivergenceFilter(DivergenceType.DNS_STALE, InactivityBand.CRITICAL, SourceType.DNS));
        assertThat(staleCritical).hasSize(1);
        assertThat(staleCritical.getFirst().machine().getCanonicalKey()).isEqualTo("PC-INT-02");
        assertThat(staleCritical.getFirst().divergences()).containsExactlyInAnyOrder(
                DivergenceType.IN_DNS_MISSING_AD,
                DivergenceType.DNS_STALE,
                DivergenceType.DNS_DUPLICATE_IP);
    }
}
