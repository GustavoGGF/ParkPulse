package com.parkpulse.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
class SourceRecordRepositoryTest {

    @Autowired
    private MachineRepository machineRepository;

    @Autowired
    private SourceRecordRepository sourceRecordRepository;

    @Test
    void shouldPersistJsonbPayloadAndQueryByMachineAndSourceType() {
        Instant now = Instant.parse("2026-12-17T14:00:00Z");
        Machine machine = machineRepository.saveAndFlush(
                new Machine("PC-LAB-01", "PC-LAB-01", InactivityBand.ACTIVE, now));

        SourceRecord adRecord = sourceRecordRepository.saveAndFlush(new SourceRecord(
                machine,
                SourceType.AD,
                "ACTIVE",
                now,
                "{\"dNSHostName\":\"pc-lab-01.corp.local\"}",
                now));

        assertThat(adRecord.getId()).isNotNull();
        assertThat(sourceRecordRepository.findByMachineId(machine.getId())).hasSize(1);
        assertThat(sourceRecordRepository.findByMachineIdAndSourceType(machine.getId(), SourceType.AD))
                .get()
                .extracting(SourceRecord::getRawPayload)
                .isEqualTo("{\"dNSHostName\":\"pc-lab-01.corp.local\"}");
        assertThat(sourceRecordRepository.findBySourceType(SourceType.AD)).hasSize(1);
        assertThat(sourceRecordRepository.findBySourceType(SourceType.DNS)).isEmpty();
    }

    @Test
    void shouldEnforceUniqueMachineAndSourceType() {
        Instant now = Instant.parse("2026-12-17T14:00:00Z");
        Machine machine = machineRepository.saveAndFlush(
                new Machine("PC-LAB-02", "PC-LAB-02", InactivityBand.ACTIVE, now));

        sourceRecordRepository.saveAndFlush(
                new SourceRecord(machine, SourceType.GLPI, "ACTIVE", now, "{\"id\":10}", now));

        SourceRecord duplicate = new SourceRecord(machine, SourceType.GLPI, "INACTIVE", now, "{\"id\":10}", now);
        assertThatThrownBy(() -> sourceRecordRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
