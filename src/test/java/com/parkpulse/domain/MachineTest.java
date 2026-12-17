package com.parkpulse.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class MachineTest {

    @Test
    void shouldCreateMachineAndUpdateIdentifiersAndActivity() {
        Instant initial = Instant.parse("2026-12-01T10:00:00Z");
        Machine machine = new Machine("PC-FIN-01", "PC-FIN-01", InactivityBand.ACTIVE, initial);

        assertThat(machine.getId()).isNull();
        assertThat(machine.getCanonicalKey()).isEqualTo("PC-FIN-01");
        assertThat(machine.getHostname()).isEqualTo("PC-FIN-01");
        assertThat(machine.getInactivityBand()).isEqualTo(InactivityBand.ACTIVE);
        assertThat(machine.getFirstSeenAt()).isEqualTo(initial);
        assertThat(machine.getLastSeenAt()).isEqualTo(initial);
        assertThat(machine.getCreatedAt()).isEqualTo(initial);
        assertThat(machine.getUpdatedAt()).isEqualTo(initial);

        Instant updatedAt = Instant.parse("2026-12-10T12:00:00Z");
        machine.updateSecondaryIdentifiers("pc-fin-01.corp.local", "SN-123", "AA:BB:CC:DD:EE:FF", updatedAt);
        assertThat(machine.getFqdn()).isEqualTo("pc-fin-01.corp.local");
        assertThat(machine.getSerialNumber()).isEqualTo("SN-123");
        assertThat(machine.getMacAddress()).isEqualTo("AA:BB:CC:DD:EE:FF");
        assertThat(machine.getUpdatedAt()).isEqualTo(updatedAt);

        Instant seenAgain = Instant.parse("2026-12-17T14:00:00Z");
        machine.updateActivity(InactivityBand.WARNING, seenAgain, seenAgain);
        assertThat(machine.getInactivityBand()).isEqualTo(InactivityBand.WARNING);
        assertThat(machine.getLastSeenAt()).isEqualTo(seenAgain);
        assertThat(machine.getUpdatedAt()).isEqualTo(seenAgain);
        assertThat(machine.getFirstSeenAt()).isEqualTo(initial);
    }
}
