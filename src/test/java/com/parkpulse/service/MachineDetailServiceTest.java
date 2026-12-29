package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.dns.DnsLookupResult;
import com.parkpulse.integration.dns.DnsMachineLookupService;
import com.parkpulse.integration.dns.DnsProperties;
import com.parkpulse.integration.dns.DnsSnapshotMapper;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.repository.SourceRecordRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MachineDetailServiceTest {

    @Mock
    private DivergenceDetectionService divergenceDetectionService;

    @Mock
    private SourceRecordRepository sourceRecordRepository;

    @Mock
    private MachineRepository machineRepository;

    @Mock
    private DnsConnectorConfigService dnsConnectorConfigService;

    @Mock
    private DnsMachineLookupService dnsMachineLookupService;

    @Mock
    private ReconciliationService reconciliationService;

    @Mock
    private GlpiConnectorConfigService glpiConnectorConfigService;

    private MachineDetailService machineDetailService;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-21T10:00:00Z"), ZoneOffset.UTC);
        DnsSnapshotMapper snapshotMapper = new DnsSnapshotMapper(objectMapper, fixedClock);
        machineDetailService = new MachineDetailService(
                divergenceDetectionService,
                sourceRecordRepository,
                machineRepository,
                dnsConnectorConfigService,
                dnsMachineLookupService,
                snapshotMapper,
                reconciliationService,
                new DnsPayloadIpExtractor(objectMapper),
                glpiConnectorConfigService,
                new GlpiMachineUrlBuilder(objectMapper),
                objectMapper,
                fixedClock);
    }

    @Test
    void findDetailReturnsLatestRecordPerSourceAndParsesDnsSummary() {
        Instant t1 = Instant.parse("2026-12-20T10:00:00Z");
        Instant t2 = Instant.parse("2026-12-21T10:00:00Z");
        Instant dnsTs = Instant.parse("2026-12-08T13:51:00Z");
        Machine machine = new Machine("PC-01", "PC-01", InactivityBand.WARNING, t1);
        MachineDivergence md = new MachineDivergence(
                machine, Set.of(SourceType.AD, SourceType.DNS), Set.of(DivergenceType.IN_AD_MISSING_GLPI));

        SourceRecord oldAd = new SourceRecord(machine, SourceType.AD, "DISABLED", t1, "{\"old\":true}", t1);
        SourceRecord newAd = new SourceRecord(machine, SourceType.AD, "ACTIVE", t2, "{\"new\":true}", t2);
        SourceRecord dns = new SourceRecord(
                machine,
                SourceType.DNS,
                "RESOLVED",
                t2,
                "{\"ip\":\"10.0.0.1\",\"dnsTimestamp\":\"2026-12-08T13:51:00Z\"}",
                t2);

        when(divergenceDetectionService.detectForMachine(1L)).thenReturn(Optional.of(md));
        when(sourceRecordRepository.findByMachineId(1L)).thenReturn(List.of(oldAd, newAd, dns));

        Optional<MachineDetail> result = machineDetailService.findDetail(1L);
        assertThat(result).isPresent();
        assertThat(result.get().machine()).isSameAs(machine);
        assertThat(result.get().divergences()).containsExactly(DivergenceType.IN_AD_MISSING_GLPI);
        assertThat(result.get().recordFor(SourceType.AD)).isSameAs(newAd);
        assertThat(result.get().recordFor(SourceType.DNS)).isSameAs(dns);
        assertThat(result.get().recordFor(SourceType.GLPI)).isNull();
        assertThat(result.get().dnsSummary()).isNotNull();
        assertThat(result.get().dnsSummary().ips()).containsExactly("10.0.0.1");
        assertThat(result.get().dnsSummary().dnsTimestamp()).isEqualTo(dnsTs);
        assertThat(result.get().dnsSummary().status()).isEqualTo("RESOLVED");
    }

    @Test
    void findDetailBuildsGlpiMachineUrlWhenGlpiRecordAndBaseUrlExist() {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        Machine machine = new Machine("PC-01", "PC-01", InactivityBand.ACTIVE, now);
        MachineDivergence md = new MachineDivergence(machine, Set.of(SourceType.GLPI), Set.of());
        SourceRecord glpi = new SourceRecord(machine, SourceType.GLPI, "ACTIVE", now, "{\"id\": 161}", now);

        when(divergenceDetectionService.detectForMachine(1L)).thenReturn(Optional.of(md));
        when(sourceRecordRepository.findByMachineId(1L)).thenReturn(List.of(glpi));
        when(glpiConnectorConfigService.resolveBaseUrl())
                .thenReturn(Optional.of("https://glpi.corp.local/apirest.php"));

        Optional<MachineDetail> result = machineDetailService.findDetail(1L);

        assertThat(result).isPresent();
        assertThat(result.get().glpiMachineUrl())
                .isEqualTo("https://glpi.corp.local/front/computer.form.php?id=161");
    }

    @Test
    void findDetailLeavesGlpiMachineUrlNullWhenBaseUrlIsMissing() {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        Machine machine = new Machine("PC-01", "PC-01", InactivityBand.ACTIVE, now);
        MachineDivergence md = new MachineDivergence(machine, Set.of(SourceType.GLPI), Set.of());
        SourceRecord glpi = new SourceRecord(machine, SourceType.GLPI, "ACTIVE", now, "{\"id\": 161}", now);

        when(divergenceDetectionService.detectForMachine(1L)).thenReturn(Optional.of(md));
        when(sourceRecordRepository.findByMachineId(1L)).thenReturn(List.of(glpi));
        when(glpiConnectorConfigService.resolveBaseUrl()).thenReturn(Optional.empty());

        Optional<MachineDetail> result = machineDetailService.findDetail(1L);

        assertThat(result).isPresent();
        assertThat(result.get().glpiMachineUrl()).isNull();
    }

    @Test
    void findDetailComputesDnsOfflineEstimateFromAdWhenDnsIsMissing() {
        Instant adLastSeen = Instant.parse("2026-12-19T06:00:00Z");
        Machine machine = new Machine("PC-01", "PC-01", InactivityBand.WARNING, adLastSeen);
        MachineDivergence md = new MachineDivergence(machine, Set.of(SourceType.AD), Set.of());
        SourceRecord ad = new SourceRecord(machine, SourceType.AD, "ACTIVE", adLastSeen, "{}", adLastSeen);

        when(divergenceDetectionService.detectForMachine(1L)).thenReturn(Optional.of(md));
        when(sourceRecordRepository.findByMachineId(1L)).thenReturn(List.of(ad));

        Optional<MachineDetail> result = machineDetailService.findDetail(1L);

        assertThat(result).isPresent();
        assertThat(result.get().dnsOfflineEstimate()).isNotNull();
        assertThat(result.get().dnsOfflineEstimate().adLastSeenAt()).isEqualTo(adLastSeen);
        assertThat(result.get().dnsOfflineEstimate().formattedElapsed()).isEqualTo("2 dias e 4 horas");
    }

    @Test
    void findDetailLeavesDnsOfflineEstimateNullWhenAdHasNoLastSeenAt() {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        Machine machine = new Machine("PC-01", "PC-01", InactivityBand.WARNING, now);
        MachineDivergence md = new MachineDivergence(machine, Set.of(SourceType.AD), Set.of());
        SourceRecord ad = new SourceRecord(machine, SourceType.AD, "ACTIVE", null, "{}", now);

        when(divergenceDetectionService.detectForMachine(1L)).thenReturn(Optional.of(md));
        when(sourceRecordRepository.findByMachineId(1L)).thenReturn(List.of(ad));

        Optional<MachineDetail> result = machineDetailService.findDetail(1L);

        assertThat(result).isPresent();
        assertThat(result.get().dnsOfflineEstimate()).isNull();
    }

    @Test
    void findDetailLeavesDnsOfflineEstimateNullWhenDnsRecordExists() {
        Instant adLastSeen = Instant.parse("2026-12-19T06:00:00Z");
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        Machine machine = new Machine("PC-01", "PC-01", InactivityBand.ACTIVE, now);
        MachineDivergence md = new MachineDivergence(machine, Set.of(SourceType.AD, SourceType.DNS), Set.of());
        SourceRecord ad = new SourceRecord(machine, SourceType.AD, "ACTIVE", adLastSeen, "{}", now);
        SourceRecord dns = new SourceRecord(machine, SourceType.DNS, "RESOLVED", now, "{\"ip\":\"10.0.0.1\"}", now);

        when(divergenceDetectionService.detectForMachine(1L)).thenReturn(Optional.of(md));
        when(sourceRecordRepository.findByMachineId(1L)).thenReturn(List.of(ad, dns));

        Optional<MachineDetail> result = machineDetailService.findDetail(1L);

        assertThat(result).isPresent();
        assertThat(result.get().dnsOfflineEstimate()).isNull();
    }

    @Test
    void findDetailReturnsEmptyWhenMachineDoesNotExist() {
        when(divergenceDetectionService.detectForMachine(99L)).thenReturn(Optional.empty());

        assertThat(machineDetailService.findDetail(99L)).isEmpty();
    }

    @Test
    void refreshDnsLooksUpReconcilesAndReturnsUpdatedDetail() {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        Instant dnsTs = Instant.parse("2026-12-08T13:51:00Z");
        Machine machine = new Machine("PC-01", "PC-01", InactivityBand.ACTIVE, now);
        DnsProperties props = new DnsProperties(true, "10.1.1.1", 53, "corp.local", null, 3000);
        DnsLookupResult lookupResult = new DnsLookupResult(
                "PC-01", "PC-01.corp.local", List.of("10.1.1.50"), List.of("pc-01.corp.local"),
                false, "RESOLVED", null, dnsTs);
        MachineDivergence md = new MachineDivergence(machine, Set.of(SourceType.DNS), Set.of());

        when(machineRepository.findById(1L)).thenReturn(Optional.of(machine));
        when(dnsConnectorConfigService.resolveRuntimeSettings()).thenReturn(Optional.of(props));
        when(dnsMachineLookupService.lookupMachine(machine, props)).thenReturn(lookupResult);
        when(divergenceDetectionService.detectForMachine(1L)).thenReturn(Optional.of(md));
        when(sourceRecordRepository.findByMachineId(1L)).thenReturn(List.of());

        Optional<MachineDetail> result = machineDetailService.refreshDns(1L);

        assertThat(result).isPresent();
        verify(reconciliationService).reconcile(org.mockito.ArgumentMatchers.any(AssetSnapshot.class));
    }

    @Test
    void refreshDnsReturnsEmptyWhenMachineNotFound() {
        when(machineRepository.findById(999L)).thenReturn(Optional.empty());

        assertThat(machineDetailService.refreshDns(999L)).isEmpty();
    }

    @Test
    void refreshDnsRemovesDnsRecordWhenNotFoundAndSkipsReconcile() {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        Machine machine = new Machine("LP00-DCONT02", "LP00-DCONT02", InactivityBand.ACTIVE, now);
        DnsProperties props = new DnsProperties(true, "10.1.1.1", 53, "corp.local", null, 3000);
        DnsLookupResult lookupResult = new DnsLookupResult(
                "LP00-DCONT02", "LP00-DCONT02.corp.local", List.of(), List.of(),
                false, "NOT_FOUND", null, null);

        when(machineRepository.findById(10L)).thenReturn(Optional.of(machine));
        when(dnsConnectorConfigService.resolveRuntimeSettings()).thenReturn(Optional.of(props));
        when(dnsMachineLookupService.lookupMachine(machine, props)).thenReturn(lookupResult);
        when(divergenceDetectionService.detectForMachine(10L)).thenReturn(Optional.empty());

        Optional<MachineDetail> result = machineDetailService.refreshDns(10L);

        assertThat(result).isEmpty();
        verify(reconciliationService).removeSourceRecord(10L, SourceType.DNS);
        verify(reconciliationService, org.mockito.Mockito.never())
                .reconcile(org.mockito.ArgumentMatchers.any(AssetSnapshot.class));
    }

    @Test
    void refreshDnsDoesNotReconcileOrRemoveWhenTimeout() {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        Machine machine = new Machine("PC-02", "PC-02", InactivityBand.ACTIVE, now);
        DnsProperties props = new DnsProperties(true, "10.1.1.1", 53, "corp.local", null, 3000);
        DnsLookupResult lookupResult = new DnsLookupResult(
                "PC-02", "PC-02.corp.local", List.of(), List.of(),
                false, "TIMEOUT", "Timeout", null);
        MachineDivergence md = new MachineDivergence(machine, Set.of(SourceType.AD), Set.of());

        when(machineRepository.findById(11L)).thenReturn(Optional.of(machine));
        when(dnsConnectorConfigService.resolveRuntimeSettings()).thenReturn(Optional.of(props));
        when(dnsMachineLookupService.lookupMachine(machine, props)).thenReturn(lookupResult);
        when(divergenceDetectionService.detectForMachine(11L)).thenReturn(Optional.of(md));
        when(sourceRecordRepository.findByMachineId(11L)).thenReturn(List.of());

        Optional<MachineDetail> result = machineDetailService.refreshDns(11L);

        assertThat(result).isPresent();
        verify(reconciliationService, org.mockito.Mockito.never())
                .reconcile(org.mockito.ArgumentMatchers.any(AssetSnapshot.class));
        verify(reconciliationService, org.mockito.Mockito.never())
                .removeSourceRecord(
                        org.mockito.ArgumentMatchers.any(),
                        org.mockito.ArgumentMatchers.any(SourceType.class));
    }
}
