package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.dns.DnsManagerClient;
import com.parkpulse.integration.dns.DnsProperties;
import com.parkpulse.repository.SourceRecordRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class DnsDuplicateIpResolutionServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-29T12:00:00Z");

    private SourceRecordRepository sourceRecordRepository;
    private DnsConnectorConfigService dnsConnectorConfigService;
    private DnsManagerClient dnsManagerClient;
    private DnsDuplicateIpResolutionService service;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        sourceRecordRepository = mock(SourceRecordRepository.class);
        dnsConnectorConfigService = mock(DnsConnectorConfigService.class);
        dnsManagerClient = mock(DnsManagerClient.class);
        objectMapper = new ObjectMapper();
        service = new DnsDuplicateIpResolutionService(
                sourceRecordRepository,
                new DnsPayloadIpExtractor(objectMapper),
                dnsConnectorConfigService,
                dnsManagerClient,
                objectMapper,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private DnsProperties winrmEnabledProps() {
        return new DnsProperties(
                true, "10.1.1.18", 53, "corp.local", null, 3000,
                true, 5986, true, "CORP\\svc", "secret", true);
    }

    private DnsProperties winrmDisabledProps() {
        return new DnsProperties(
                true, "10.1.1.18", 53, "corp.local", null, 3000,
                false, 5986, true, null, null, true);
    }

    private Machine machine(Long id, String hostname) {
        Machine m = new Machine(hostname, hostname, InactivityBand.ACTIVE, NOW);
        ReflectionTestUtils.setField(m, "id", id);
        return m;
    }

    private SourceRecord dnsRecord(Machine machine, Instant lastSeenAt, String rawPayload) {
        return new SourceRecord(machine, SourceType.DNS, "OK", lastSeenAt, rawPayload, NOW);
    }

    @Test
    void returnsWinRmNotConfiguredWhenConnectorOrWinRmIsDisabled() {
        when(dnsConnectorConfigService.resolveRuntimeSettings()).thenReturn(Optional.empty());
        assertThat(service.isWinRmAvailable()).isFalse();
        DnsDuplicateIpResolutionResult res1 = service.resolveAllDuplicateIps();
        assertThat(res1.winrmConfigured()).isFalse();
        assertThat(res1.summaryMessage()).contains("WinRM");

        when(dnsConnectorConfigService.resolveRuntimeSettings()).thenReturn(Optional.of(winrmDisabledProps()));
        assertThat(service.isWinRmAvailable()).isFalse();
        DnsDuplicateIpResolutionResult res2 = service.resolveAllDuplicateIps();
        assertThat(res2.winrmConfigured()).isFalse();
        verifyNoInteractions(sourceRecordRepository, dnsManagerClient);
    }

    @Test
    void returnsZeroCountsWhenNoDuplicateIpsExist() {
        when(dnsConnectorConfigService.resolveRuntimeSettings()).thenReturn(Optional.of(winrmEnabledProps()));
        Machine m1 = machine(1L, "PC-01");
        Machine m2 = machine(2L, "PC-02");
        when(sourceRecordRepository.findBySourceType(SourceType.DNS)).thenReturn(List.of(
                dnsRecord(m1, NOW.minusSeconds(60), "{\"ip\":\"10.1.1.10\"}"),
                dnsRecord(m2, NOW, "{\"ip\":\"10.1.1.20\"}")));

        DnsDuplicateIpResolutionResult result = service.resolveAllDuplicateIps();

        assertThat(result.winrmConfigured()).isTrue();
        assertThat(result.duplicateIpsFound()).isZero();
        assertThat(result.resolvedIpsCount()).isZero();
        assertThat(result.removedRecordsCount()).isZero();
        assertThat(result.summaryMessage()).contains("Nenhum IP duplicado");
        verifyNoInteractions(dnsManagerClient);
    }

    @Test
    void removesOlderRecordInWinRmAndDeletesLocalSourceRecordWhenSingleIp() {
        DnsProperties props = winrmEnabledProps();
        when(dnsConnectorConfigService.resolveRuntimeSettings()).thenReturn(Optional.of(props));
        Machine older = machine(1L, "PC-OLD");
        Machine newer = machine(2L, "PC-NEW");
        SourceRecord oldRec = dnsRecord(older, NOW.minusSeconds(3600), "{\"ip\":\"10.1.1.50\"}");
        SourceRecord newRec = dnsRecord(newer, NOW.minusSeconds(60), "{\"ip\":\"10.1.1.50\"}");
        when(sourceRecordRepository.findBySourceType(SourceType.DNS)).thenReturn(List.of(oldRec, newRec));

        DnsDuplicateIpResolutionResult result = service.resolveAllDuplicateIps();

        assertThat(result.duplicateIpsFound()).isEqualTo(1);
        assertThat(result.resolvedIpsCount()).isEqualTo(1);
        assertThat(result.removedRecordsCount()).isEqualTo(1);
        assertThat(result.hasManualReview()).isFalse();
        assertThat(result.hasFailures()).isFalse();
        verify(dnsManagerClient).removeHostARecord("PC-OLD", "10.1.1.50", props);
        verify(dnsManagerClient, never()).removeHostARecord(eq("PC-NEW"), any(), any());
        verify(sourceRecordRepository).delete(oldRec);
        verify(sourceRecordRepository, never()).delete(newRec);
    }

    @Test
    void stripsOnlyDuplicateIpFromMultiIpPayloadWithoutDeletingSourceRecord() throws Exception {
        DnsProperties props = winrmEnabledProps();
        when(dnsConnectorConfigService.resolveRuntimeSettings()).thenReturn(Optional.of(props));
        Machine older = machine(1L, "PC-MULTI");
        Machine newer = machine(2L, "PC-NEW");
        SourceRecord oldRec = dnsRecord(older, NOW.minusSeconds(3600),
                "{\"ip\":\"10.1.1.50\",\"ips\":[\"10.1.1.50\",\"10.1.1.51\"]}");
        SourceRecord newRec = dnsRecord(newer, NOW, "{\"ip\":\"10.1.1.50\"}");
        when(sourceRecordRepository.findBySourceType(SourceType.DNS)).thenReturn(List.of(oldRec, newRec));

        DnsDuplicateIpResolutionResult result = service.resolveAllDuplicateIps();

        assertThat(result.resolvedIpsCount()).isEqualTo(1);
        assertThat(result.removedRecordsCount()).isEqualTo(1);
        verify(sourceRecordRepository, never()).delete(oldRec);
        verify(sourceRecordRepository).save(oldRec);
        assertThat(new DnsPayloadIpExtractor(objectMapper).extractIps(oldRec.getRawPayload()))
                .containsExactly("10.1.1.51");
    }

    @Test
    void flagsManualReviewWithoutDeletingWhenTimestampIsNull() {
        when(dnsConnectorConfigService.resolveRuntimeSettings()).thenReturn(Optional.of(winrmEnabledProps()));
        Machine staticHost = machine(1L, "PC-STATIC");
        Machine dynamicHost = machine(2L, "PC-DYN");
        when(sourceRecordRepository.findBySourceType(SourceType.DNS)).thenReturn(List.of(
                dnsRecord(staticHost, null, "{\"ip\":\"10.1.1.60\"}"),
                dnsRecord(dynamicHost, NOW, "{\"ip\":\"10.1.1.60\"}")));

        DnsDuplicateIpResolutionResult result = service.resolveAllDuplicateIps();

        assertThat(result.duplicateIpsFound()).isEqualTo(1);
        assertThat(result.resolvedIpsCount()).isZero();
        assertThat(result.removedRecordsCount()).isZero();
        assertThat(result.hasManualReview()).isTrue();
        assertThat(result.manualReviewIps()).singleElement().asString().contains("10.1.1.60").contains("revisão manual");
        verifyNoInteractions(dnsManagerClient);
        verify(sourceRecordRepository, never()).delete(any());
    }

    @Test
    void flagsManualReviewWithoutDeletingWhenLatestTimestampIsTied() {
        when(dnsConnectorConfigService.resolveRuntimeSettings()).thenReturn(Optional.of(winrmEnabledProps()));
        Machine m1 = machine(1L, "PC-A");
        Machine m2 = machine(2L, "PC-B");
        when(sourceRecordRepository.findBySourceType(SourceType.DNS)).thenReturn(List.of(
                dnsRecord(m1, NOW, "{\"ip\":\"10.1.1.70\"}"),
                dnsRecord(m2, NOW, "{\"ip\":\"10.1.1.70\"}")));

        DnsDuplicateIpResolutionResult result = service.resolveAllDuplicateIps();

        assertThat(result.duplicateIpsFound()).isEqualTo(1);
        assertThat(result.resolvedIpsCount()).isZero();
        assertThat(result.removedRecordsCount()).isZero();
        assertThat(result.hasManualReview()).isTrue();
        assertThat(result.manualReviewIps()).singleElement().asString().contains("10.1.1.70").contains("empate");
        verifyNoInteractions(dnsManagerClient);
        verify(sourceRecordRepository, never()).delete(any());
    }

    @Test
    void leavesLocalRecordUntouchedAndReportsFailureWhenWinRmThrows() {
        DnsProperties props = winrmEnabledProps();
        when(dnsConnectorConfigService.resolveRuntimeSettings()).thenReturn(Optional.of(props));
        Machine older = machine(1L, "PC-OLD");
        Machine newer = machine(2L, "PC-NEW");
        SourceRecord oldRec = dnsRecord(older, NOW.minusSeconds(3600), "{\"ip\":\"10.1.1.80\"}");
        SourceRecord newRec = dnsRecord(newer, NOW, "{\"ip\":\"10.1.1.80\"}");
        when(sourceRecordRepository.findBySourceType(SourceType.DNS)).thenReturn(List.of(oldRec, newRec));
        doThrow(new RuntimeException("Access denied"))
                .when(dnsManagerClient).removeHostARecord("PC-OLD", "10.1.1.80", props);

        DnsDuplicateIpResolutionResult result = service.resolveAllDuplicateIps();

        assertThat(result.duplicateIpsFound()).isEqualTo(1);
        assertThat(result.resolvedIpsCount()).isZero();
        assertThat(result.removedRecordsCount()).isZero();
        assertThat(result.hasFailures()).isTrue();
        assertThat(result.failedEntries()).singleElement().asString()
                .contains("PC-OLD")
                .contains("10.1.1.80")
                .contains("Access denied");
        verify(sourceRecordRepository, never()).delete(any());
        verify(sourceRecordRepository, never()).save(any());
    }
}
