package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.repository.MachineRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MachineMatcherTest {

    @Mock
    private MachineRepository machineRepository;

    private MachineMatcher matcher;

    @BeforeEach
    void setUp() {
        matcher = new MachineMatcher(machineRepository);
    }

    @Test
    void shouldMatchByCanonicalKeyFirst() {
        Machine existing = new Machine("PC-FIN-01", "PC-FIN-01", InactivityBand.ACTIVE, Instant.now());
        AssetSnapshot snapshot = AssetSnapshot.of(
                SourceType.AD, "pc-fin-01.corp.local", "pc-fin-01.corp.local", "SN-1", "AA:BB:CC:DD:EE:FF",
                "Windows 11", "ACTIVE", Instant.now(), "{}");
        when(machineRepository.findByCanonicalKeyIgnoreCase("PC-FIN-01")).thenReturn(Optional.of(existing));

        Optional<Machine> result = matcher.findMatch(snapshot);

        assertThat(result).contains(existing);
        verify(machineRepository).findByCanonicalKeyIgnoreCase("PC-FIN-01");
    }

    @Test
    void shouldFallbackToHostnameWhenCanonicalKeyNotFound() {
        Machine existing = new Machine("OLD-KEY", "PC-FIN-01", InactivityBand.ACTIVE, Instant.now());
        AssetSnapshot snapshot = AssetSnapshot.of(
                SourceType.AD, "PC-FIN-01", null, null, null, null, null, Instant.now(), "{}");
        when(machineRepository.findByCanonicalKeyIgnoreCase("PC-FIN-01")).thenReturn(Optional.empty());
        when(machineRepository.findByHostnameIgnoreCase("PC-FIN-01")).thenReturn(Optional.of(existing));

        Optional<Machine> result = matcher.findMatch(snapshot);

        assertThat(result).contains(existing);
        verify(machineRepository).findByHostnameIgnoreCase("PC-FIN-01");
    }

    @Test
    void shouldFallbackToFqdnThenSerialThenMac() {
        Machine byMac = new Machine("PC-RENAMED", "PC-RENAMED", InactivityBand.ACTIVE, Instant.now());
        AssetSnapshot snapshot = AssetSnapshot.of(
                SourceType.GLPI, "PC-NEW", "pc-new.corp.local", "SN-999", "00:11:22:33:44:55",
                null, null, Instant.now(), "{}");

        when(machineRepository.findByCanonicalKeyIgnoreCase("PC-NEW")).thenReturn(Optional.empty());
        when(machineRepository.findByHostnameIgnoreCase("PC-NEW")).thenReturn(Optional.empty());
        when(machineRepository.findByFqdnIgnoreCase("pc-new.corp.local")).thenReturn(Optional.empty());
        when(machineRepository.findBySerialNumberIgnoreCase("SN-999")).thenReturn(Optional.empty());
        when(machineRepository.findByMacAddressIgnoreCase("00:11:22:33:44:55")).thenReturn(Optional.of(byMac));

        Optional<Machine> result = matcher.findMatch(snapshot);

        assertThat(result).contains(byMac);
        verify(machineRepository).findByFqdnIgnoreCase("pc-new.corp.local");
        verify(machineRepository).findBySerialNumberIgnoreCase("SN-999");
        verify(machineRepository).findByMacAddressIgnoreCase("00:11:22:33:44:55");
    }

    @Test
    void shouldMatchByFqdnOrSerialWhenFoundEarlier() {
        Machine byFqdn = new Machine("PC-01", "PC-01", InactivityBand.ACTIVE, Instant.now());
        AssetSnapshot fqdnSnap = new AssetSnapshot(
                SourceType.DNS, null, null, "pc-01.corp.local", null, null, null, null, Instant.now(), "{}");
        when(machineRepository.findByFqdnIgnoreCase("pc-01.corp.local")).thenReturn(Optional.of(byFqdn));

        assertThat(matcher.findMatch(fqdnSnap)).contains(byFqdn);

        Machine bySerial = new Machine("PC-02", "PC-02", InactivityBand.ACTIVE, Instant.now());
        AssetSnapshot serialSnap = new AssetSnapshot(
                SourceType.GLPI, null, null, null, "SN-123", null, null, null, Instant.now(), "{}");
        when(machineRepository.findBySerialNumberIgnoreCase("SN-123")).thenReturn(Optional.of(bySerial));

        assertThat(matcher.findMatch(serialSnap)).contains(bySerial);
    }

    @Test
    void shouldReturnEmptyWhenNoIdentifiersPresent() {
        AssetSnapshot emptySnap = new AssetSnapshot(
                SourceType.DNS, null, null, null, null, null, null, null, Instant.now(), "{}");

        Optional<Machine> result = matcher.findMatch(emptySnap);

        assertThat(result).isEmpty();
        verifyNoInteractions(machineRepository);
    }

    @Test
    void shouldResolveCanonicalKeyWithFallbacksAndRejectEmpty() {
        AssetSnapshot withHost = AssetSnapshot.of(
                SourceType.AD, "pc-01.corp.local", "pc-01.corp.local", "SN-1", "00:11:22:33:44:55",
                null, null, Instant.now(), "{}");
        assertThat(matcher.resolveCanonicalKey(withHost)).isEqualTo("PC-01");

        AssetSnapshot withFqdnOnly = new AssetSnapshot(
                SourceType.DNS, null, null, "pc-02.corp.local", null, null, null, null, Instant.now(), "{}");
        assertThat(matcher.resolveCanonicalKey(withFqdnOnly)).isEqualTo("PC-02");

        AssetSnapshot withSerialOnly = new AssetSnapshot(
                SourceType.GLPI, null, null, null, "SN-777", null, null, null, Instant.now(), "{}");
        assertThat(matcher.resolveCanonicalKey(withSerialOnly)).isEqualTo("SERIAL:SN-777");

        AssetSnapshot withMacOnly = new AssetSnapshot(
                SourceType.MESHCENTRAL, null, null, null, null, "AA:BB:CC:DD:EE:FF", null, null, Instant.now(), "{}");
        assertThat(matcher.resolveCanonicalKey(withMacOnly)).isEqualTo("MAC:AA:BB:CC:DD:EE:FF");

        AssetSnapshot noIdentifiers = new AssetSnapshot(
                SourceType.AD, null, null, null, null, null, null, null, Instant.now(), "{}");
        assertThatThrownBy(() -> matcher.resolveCanonicalKey(noIdentifiers))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
