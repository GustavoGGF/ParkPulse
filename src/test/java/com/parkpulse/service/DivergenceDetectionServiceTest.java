package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.config.DivergenceProperties;
import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.repository.SourceRecordRepository;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DivergenceDetectionServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-18T12:00:00Z");

    @Mock
    private MachineRepository machineRepository;

    @Mock
    private SourceRecordRepository sourceRecordRepository;

    private DivergenceDetectionService service;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new DivergenceDetectionService(
                machineRepository,
                sourceRecordRepository,
                new DnsPayloadIpExtractor(new ObjectMapper()),
                new DivergenceProperties(90),
                fixedClock);
    }

    @Test
    void shouldDetectInAdMissingGlpiAndMissingMeshCentral() {
        Machine machine = machineWithId(1L, "PC-01", InactivityBand.ACTIVE);
        SourceRecord ad = record(machine, SourceType.AD, "ACTIVE", NOW, "{}");

        Set<DivergenceType> result = service.evaluate(machine, List.of(ad));

        assertThat(result).containsExactlyInAnyOrder(
                DivergenceType.IN_AD_MISSING_GLPI,
                DivergenceType.MISSING_MESHCENTRAL_AGENT,
                DivergenceType.MISSING_DNS);
    }

    @Test
    void shouldDetectInDnsMissingAd() {
        Machine machine = machineWithId(2L, "PC-02", InactivityBand.WARNING);
        SourceRecord dns = record(machine, SourceType.DNS, "ACTIVE", NOW.minus(10, ChronoUnit.DAYS), "{\"ip\":\"10.0.0.2\"}");

        Set<DivergenceType> result = service.evaluate(machine, List.of(dns));

        assertThat(result).containsExactly(DivergenceType.IN_DNS_MISSING_AD);
    }

    @Test
    void shouldDetectInGlpiAndMeshCentralMissingAd() {
        Machine machine = machineWithId(20L, "PC-20", InactivityBand.ACTIVE);
        SourceRecord glpi = record(machine, SourceType.GLPI, "ACTIVE", NOW, "{}");
        SourceRecord mesh = record(machine, SourceType.MESHCENTRAL, "ONLINE", NOW, "{}");

        Set<DivergenceType> glpiOnly = service.evaluate(machine, List.of(glpi));
        assertThat(glpiOnly).containsExactlyInAnyOrder(
                DivergenceType.IN_GLPI_MISSING_AD,
                DivergenceType.MISSING_MESHCENTRAL_AGENT,
                DivergenceType.MISSING_DNS);

        Set<DivergenceType> glpiAndMesh = service.evaluate(machine, List.of(glpi, mesh));
        assertThat(glpiAndMesh).containsExactlyInAnyOrder(
                DivergenceType.IN_GLPI_MISSING_AD,
                DivergenceType.IN_MESHCENTRAL_MISSING_AD,
                DivergenceType.MISSING_DNS);
    }

    @Test
    void shouldDetectDisabledInAdActiveInOther() {
        Machine machine = machineWithId(3L, "PC-03", InactivityBand.INACTIVE);
        SourceRecord ad = record(machine, SourceType.AD, "DISABLED", NOW, "{}");
        SourceRecord glpi = record(machine, SourceType.GLPI, "ACTIVE", NOW, "{}");
        SourceRecord mesh = record(machine, SourceType.MESHCENTRAL, "ONLINE", NOW, "{}");

        Set<DivergenceType> result = service.evaluate(machine, List.of(ad, glpi, mesh));

        assertThat(result).containsExactlyInAnyOrder(
                DivergenceType.DISABLED_IN_AD_ACTIVE_IN_OTHER, DivergenceType.MISSING_DNS);
    }

    @Test
    void shouldDetectDnsStaleAtBoundaryAndNullLastSeen() {
        Machine machine = machineWithId(4L, "PC-04", InactivityBand.CRITICAL);
        SourceRecord ad = record(machine, SourceType.AD, "ACTIVE", NOW, "{}");
        SourceRecord glpi = record(machine, SourceType.GLPI, "ACTIVE", NOW, "{}");
        SourceRecord mesh = record(machine, SourceType.MESHCENTRAL, "ONLINE", NOW, "{}");

        SourceRecord dnsAt90Days = record(machine, SourceType.DNS, "ACTIVE", NOW.minus(90, ChronoUnit.DAYS), "{\"ip\":\"10.0.0.4\"}");
        assertThat(service.evaluate(machine, List.of(ad, glpi, mesh, dnsAt90Days))).isEmpty();

        SourceRecord dnsAt91Days = record(machine, SourceType.DNS, "ACTIVE", NOW.minus(91, ChronoUnit.DAYS), "{\"ip\":\"10.0.0.4\"}");
        assertThat(service.evaluate(machine, List.of(ad, glpi, mesh, dnsAt91Days)))
                .containsExactly(DivergenceType.DNS_STALE);

        SourceRecord dnsNullLastSeen = record(machine, SourceType.DNS, "ACTIVE", null, "{\"ip\":\"10.0.0.4\"}");
        assertThat(service.evaluate(machine, List.of(ad, glpi, mesh, dnsNullLastSeen)))
                .containsExactly(DivergenceType.DNS_STALE);
    }

    @Test
    void shouldDetectDuplicateDnsIpAcrossDifferentMachinesAndFilterResults() {
        Machine m1 = machineWithId(10L, "PC-10", InactivityBand.ACTIVE);
        Machine m2 = machineWithId(11L, "PC-11", InactivityBand.WARNING);

        SourceRecord m1Ad = record(m1, SourceType.AD, "ACTIVE", NOW, "{}");
        SourceRecord m1Glpi = record(m1, SourceType.GLPI, "ACTIVE", NOW, "{}");
        SourceRecord m1Mesh = record(m1, SourceType.MESHCENTRAL, "ONLINE", NOW, "{}");
        SourceRecord m1Dns = record(m1, SourceType.DNS, "ACTIVE", NOW, "{\"ip\":\"10.10.10.50\"}");

        SourceRecord m2Ad = record(m2, SourceType.AD, "ACTIVE", NOW, "{}");
        SourceRecord m2Glpi = record(m2, SourceType.GLPI, "ACTIVE", NOW, "{}");
        SourceRecord m2Mesh = record(m2, SourceType.MESHCENTRAL, "ONLINE", NOW, "{}");
        SourceRecord m2Dns = record(m2, SourceType.DNS, "ACTIVE", NOW, "{\"ip\":\"10.10.10.50\"}");

        when(machineRepository.findAll()).thenReturn(List.of(m1, m2));
        when(sourceRecordRepository.findAll()).thenReturn(
                List.of(m1Ad, m1Glpi, m1Mesh, m1Dns, m2Ad, m2Glpi, m2Mesh, m2Dns));

        List<MachineDivergence> all = service.findByFilter(null);
        assertThat(all).hasSize(2);
        assertThat(all).allSatisfy(item ->
                assertThat(item.divergences()).containsExactly(DivergenceType.DNS_DUPLICATE_IP));

        List<MachineDivergence> filtered = service.findByFilter(
                new DivergenceFilter(DivergenceType.DNS_DUPLICATE_IP, InactivityBand.WARNING, SourceType.DNS));
        assertThat(filtered).hasSize(1);
        assertThat(filtered.getFirst().machine().getHostname()).isEqualTo("PC-11");
    }

    @Test
    void shouldDetectForMachineWhenFoundAndReturnEmptyWhenNotFound() {
        Machine m1 = machineWithId(20L, "PC-20", InactivityBand.ACTIVE);
        SourceRecord dns = record(m1, SourceType.DNS, "ACTIVE", NOW, "{\"ip\":\"10.20.0.1\"}");
        when(machineRepository.findById(20L)).thenReturn(Optional.of(m1));
        when(sourceRecordRepository.findByMachineId(20L)).thenReturn(List.of(dns));
        when(sourceRecordRepository.findBySourceType(SourceType.DNS)).thenReturn(List.of(dns));
        when(machineRepository.findById(999L)).thenReturn(Optional.empty());

        Optional<MachineDivergence> found = service.detectForMachine(20L);
        assertThat(found).isPresent();
        assertThat(found.get().divergences()).containsExactly(DivergenceType.IN_DNS_MISSING_AD);
        assertThat(service.detectForMachine(999L)).isEmpty();
    }

    @Test
    void shouldIgnoreEmptyNotFoundDnsRecordInPresentSourcesAndDivergences() {
        Machine m1 = machineWithId(25L, "LP00-DCONT02", InactivityBand.ACTIVE);
        SourceRecord emptyDns = record(
                m1,
                SourceType.DNS,
                "NOT_FOUND",
                NOW,
                "{\"ips\":[],\"orphan\":false,\"status\":\"NOT_FOUND\",\"ptrHostnames\":[]}");
        when(machineRepository.findById(25L)).thenReturn(Optional.of(m1));
        when(sourceRecordRepository.findByMachineId(25L)).thenReturn(List.of(emptyDns));
        when(sourceRecordRepository.findBySourceType(SourceType.DNS)).thenReturn(List.of(emptyDns));

        Optional<MachineDivergence> found = service.detectForMachine(25L);
        assertThat(found).isPresent();
        assertThat(found.get().presentSources()).isEmpty();
        assertThat(found.get().divergences()).isEmpty();
    }

    @Test
    void shouldFilterByHostnameAndFqdnCaseInsensitively() {
        Machine m1 = machineWithId(30L, "PC-FIN-01", InactivityBand.ACTIVE);
        m1.updateSecondaryIdentifiers("pc-fin-01.corp.local", null, null, NOW);
        Machine m2 = machineWithId(31L, "PC-HR-02", InactivityBand.ACTIVE);
        m2.updateSecondaryIdentifiers("pc-hr-02.branch.local", null, null, NOW);

        when(machineRepository.findAll()).thenReturn(List.of(m1, m2));
        when(sourceRecordRepository.findAll()).thenReturn(List.of());

        List<MachineDivergence> byHostname = service.findByFilter(
                new DivergenceFilter(null, null, null, "fin"));
        assertThat(byHostname).extracting(i -> i.machine().getHostname()).containsExactly("PC-FIN-01");

        List<MachineDivergence> byFqdn = service.findByFilter(
                new DivergenceFilter(null, null, null, "BRANCH.LOCAL"));
        assertThat(byFqdn).extracting(i -> i.machine().getHostname()).containsExactly("PC-HR-02");

        List<MachineDivergence> blank = service.findByFilter(
                new DivergenceFilter(null, null, null, "   "));
        assertThat(blank).hasSize(2);
    }

    @Test
    void shouldDetectMissingDnsWhenActiveInAnyOtherSourceAndNoEffectiveDns() {
        Machine m1 = machineWithId(40L, "PC-40", InactivityBand.ACTIVE);
        SourceRecord ad = record(m1, SourceType.AD, "ACTIVE", NOW, "{}");
        SourceRecord glpi = record(m1, SourceType.GLPI, "ACTIVE", NOW, "{}");
        SourceRecord mesh = record(m1, SourceType.MESHCENTRAL, "ONLINE", NOW, "{}");
        SourceRecord emptyDns = record(
                m1,
                SourceType.DNS,
                "NOT_FOUND",
                NOW,
                "{\"ips\":[],\"orphan\":false,\"status\":\"NOT_FOUND\",\"ptrHostnames\":[]}");
        SourceRecord effectiveDns = record(m1, SourceType.DNS, "ACTIVE", NOW, "{\"ip\":\"10.40.0.1\"}");

        assertThat(service.evaluate(m1, List.of(ad, glpi, mesh)))
                .containsExactly(DivergenceType.MISSING_DNS);
        assertThat(service.evaluate(m1, List.of(ad, glpi, mesh, emptyDns)))
                .containsExactly(DivergenceType.MISSING_DNS);
        assertThat(service.evaluate(m1, List.of(mesh)))
                .containsExactlyInAnyOrder(DivergenceType.IN_MESHCENTRAL_MISSING_AD, DivergenceType.MISSING_DNS);
        assertThat(service.evaluate(m1, List.of(ad, glpi, mesh, effectiveDns))).isEmpty();
    }

    @Test
    void shouldNotDetectMissingDnsWhenNoSourceIsActive() {
        Machine m1 = machineWithId(41L, "PC-41", InactivityBand.INACTIVE);
        SourceRecord disabledAd = record(m1, SourceType.AD, "DISABLED", NOW, "{}");

        assertThat(service.evaluate(m1, List.of(disabledAd))).isEmpty();
    }

    private Machine machineWithId(Long id, String hostname, InactivityBand band) {
        Machine machine = new Machine(hostname, hostname, band, NOW);
        try {
            Field idField = Machine.class.getDeclaredField("id");
            idField.setAccessible(true);
            idField.set(machine, id);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
        return machine;
    }

    private SourceRecord record(
            Machine machine, SourceType sourceType, String status, Instant lastSeenAt, String payload) {
        return new SourceRecord(machine, sourceType, status, lastSeenAt, payload, NOW);
    }
}