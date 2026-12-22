package com.parkpulse.integration.dns;

import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DnsMachineLookupServiceTest {

    private final DnsLookupClient lookupClient = mock(DnsLookupClient.class);
    private final DnsManagerClient dnsManagerClient = mock(DnsManagerClient.class);
    private final DnsMachineLookupService service = new DnsMachineLookupService(lookupClient, dnsManagerClient);

    @Test
    void returnsResolvedResultFromWinrmDnsManagerWithTimestamp() {
        DnsProperties props = new DnsProperties(
                true, "10.1.1.18", 53, "corp.local", null, 3000,
                true, 5986, true, "admin", "secret", true);
        Machine machine = new Machine("WS-01", "WS-01", InactivityBand.ACTIVE, Instant.now());
        Instant ts = Instant.parse("2026-12-08T13:51:00Z");

        when(dnsManagerClient.fetchHostARecords("ws-01", props))
                .thenReturn(List.of(new DnsManagerRecord("WS-01", "10.1.1.50", ts)));
        when(lookupClient.lookupPtr("10.1.1.50", props)).thenReturn(List.of("ws-01.corp.local"));

        DnsLookupResult result = service.lookupMachine(machine, props);

        assertThat(result).isNotNull();
        assertThat(result.status()).isEqualTo("RESOLVED");
        assertThat(result.resolvedIps()).containsExactly("10.1.1.50");
        assertThat(result.dnsTimestamp()).isEqualTo(ts);
    }

    @Test
    void usesPreloadedZoneSnapshotWithoutCallingHostQuery() {
        DnsProperties props = new DnsProperties(
                true, "10.1.1.18", 53, "corp.local", null, 3000,
                true, 5986, true, "admin", "secret", true);
        Machine machine = new Machine("WS-02", "WS-02", InactivityBand.ACTIVE, Instant.now());
        Instant older = Instant.parse("2026-12-01T08:00:00Z");
        Instant newer = Instant.parse("2026-12-10T08:00:00Z");
        Map<String, List<DnsManagerRecord>> snapshot = Map.of(
                "ws-02", List.of(
                        new DnsManagerRecord("WS-02", "10.1.1.60", older),
                        new DnsManagerRecord("WS-02", "10.1.1.61", newer)));

        when(lookupClient.lookupPtr("10.1.1.60", props)).thenReturn(List.of("ws-02.corp.local"));
        when(lookupClient.lookupPtr("10.1.1.61", props)).thenReturn(List.of("ws-02.corp.local"));

        DnsLookupResult result = service.lookupMachine(machine, props, new java.util.LinkedHashSet<>(), snapshot);

        assertThat(result.status()).isEqualTo("RESOLVED");
        assertThat(result.resolvedIps()).containsExactly("10.1.1.60", "10.1.1.61");
        assertThat(result.dnsTimestamp()).isEqualTo(newer);
    }

    @Test
    void fallsBackToDnsJavaLookupWhenWinrmIsDisabled() {
        DnsProperties props = new DnsProperties(true, "10.1.1.1", 53, "corp.local", null, 3000);
        Machine machine = new Machine("WS-03", "WS-03", InactivityBand.ACTIVE, Instant.now());

        when(lookupClient.lookupA("WS-03.corp.local", props)).thenReturn(List.of("10.1.1.70"));
        when(lookupClient.lookupPtr("10.1.1.70", props)).thenReturn(List.of("ws-03.corp.local"));

        DnsLookupResult result = service.lookupMachine(machine, props);

        assertThat(result.status()).isEqualTo("RESOLVED");
        assertThat(result.resolvedIps()).containsExactly("10.1.1.70");
        assertThat(result.dnsTimestamp()).isNull();
    }

    @Test
    void returnsNotFoundWhenNoRecordsInManager() {
        DnsProperties props = new DnsProperties(
                true, "10.1.1.18", 53, "corp.local", null, 3000,
                true, 5986, true, "admin", "secret", true);
        Machine machine = new Machine("WS-404", "WS-404", InactivityBand.ACTIVE, Instant.now());

        when(dnsManagerClient.fetchHostARecords("ws-404", props)).thenReturn(List.of());

        DnsLookupResult result = service.lookupMachine(machine, props);

        assertThat(result.status()).isEqualTo("NOT_FOUND");
        assertThat(result.dnsTimestamp()).isNull();
    }

    @Test
    void returnsTimeoutStatusWhenDnsLookupTimesOut() {
        DnsProperties props = new DnsProperties(true, "10.1.1.1", 53, "corp.local", null, 3000);
        Machine machine = new Machine("WS-TO", "WS-TO", InactivityBand.ACTIVE, Instant.now());

        when(lookupClient.lookupA("WS-TO.corp.local", props))
                .thenThrow(new DnsJavaLookupClient.DnsLookupException("Timeout/TRY_AGAIN"));

        DnsLookupResult result = service.lookupMachine(machine, props);

        assertThat(result.status()).isEqualTo("TIMEOUT");
        assertThat(result.dnsTimestamp()).isNull();
    }
}
