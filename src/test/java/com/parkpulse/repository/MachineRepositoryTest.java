package com.parkpulse.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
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
class MachineRepositoryTest {

    @Autowired
    private MachineRepository machineRepository;

    @Test
    void shouldPersistAndQueryMachineByPrimaryAndSecondaryKeys() {
        Instant now = Instant.parse("2026-12-17T14:00:00Z");
        Machine machine = new Machine("PC-FIN-01", "PC-FIN-01", InactivityBand.ACTIVE, now);
        machine.updateSecondaryIdentifiers("pc-fin-01.corp.local", "SN-9988", "00:11:22:33:44:55", now);
        machineRepository.saveAndFlush(machine);

        assertThat(machineRepository.findByCanonicalKeyIgnoreCase("pc-fin-01")).isPresent();
        assertThat(machineRepository.findByHostnameIgnoreCase("pc-fin-01")).isPresent();
        assertThat(machineRepository.findByFqdnIgnoreCase("PC-FIN-01.CORP.LOCAL")).isPresent();
        assertThat(machineRepository.findBySerialNumberIgnoreCase("sn-9988")).isPresent();
        assertThat(machineRepository.findByMacAddressIgnoreCase("00:11:22:33:44:55")).isPresent();
        assertThat(machineRepository.findByInactivityBand(InactivityBand.ACTIVE)).hasSize(1);
        assertThat(machineRepository.countByInactivityBand(InactivityBand.ACTIVE)).isEqualTo(1L);
        assertThat(machineRepository.countByInactivityBand(InactivityBand.CRITICAL)).isZero();
    }

    @Test
    void shouldEnforceUniqueCanonicalKey() {
        Instant now = Instant.parse("2026-12-17T14:00:00Z");
        machineRepository.saveAndFlush(new Machine("PC-DUP-01", "PC-DUP-01", InactivityBand.ACTIVE, now));

        Machine duplicate = new Machine("PC-DUP-01", "PC-DUP-01", InactivityBand.WARNING, now);
        assertThatThrownBy(() -> machineRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
