package com.parkpulse.integration.dns;

import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DnsMachineLookupServiceTest {

    private final DnsLookupClient lookupClient = mock(DnsLookupClient.class);
    private final AdDnsTimestampClient timestampClient = mock(AdDnsTimestampClient.class);
    private final DnsMachineLookupService service = new DnsMachineLookupService(lookupClient, timestampClient);

    @Test
    void returnsResolvedResultWithAdCreateTimestamp() {
        DnsProperties props = new DnsProperties(true, "10.1.1.1", 53, "corp.local", null, 3000);
        Machine machine = new Machine("WS-01", "WS-01", InactivityBand.ACTIVE, Instant.now());
        Instant ts = Instant.parse("2026-12-08T13:51:00Z");

        when(timestampClient.fetchCreateTimestamp("WS-01", "WS-01.corp.local")).thenReturn(Optional.of(ts));
        when(lookupClient.lookupA("WS-01.corp.local", props)).thenReturn(List.of("10.1.1.50"));
        when(lookupClient.lookupPtr("10.1.1.50", props)).thenReturn(List.of("ws-01.corp.local"));

        DnsLookupResult result = service.lookupMachine(machine, props);

        assertThat(result).isNotNull();
        assertThat(result.status()).isEqualTo("RESOLVED");
        assertThat(result.resolvedIps()).containsExactly("10.1.1.50");
        assertThat(result.dnsTimestamp()).isEqualTo(ts);
    }

    @Test
    void returnsNotFoundButKeepsTimestampWhenPresent() {
        DnsProperties props = new DnsProperties(true, "10.1.1.1", 53, "corp.local", null, 3000);
        Machine machine = new Machine("WS-404", "WS-404", InactivityBand.ACTIVE, Instant.now());
        Instant ts = Instant.parse("2026-12-01T08:00:00Z");

        when(timestampClient.fetchCreateTimestamp("WS-404", "WS-404.corp.local")).thenReturn(Optional.of(ts));
        when(lookupClient.lookupA("WS-404.corp.local", props)).thenReturn(List.of());

        DnsLookupResult result = service.lookupMachine(machine, props);

        assertThat(result.status()).isEqualTo("NOT_FOUND");
        assertThat(result.dnsTimestamp()).isEqualTo(ts);
    }

    @Test
    void returnsTimeoutStatusWhenDnsLookupTimesOut() {
        DnsProperties props = new DnsProperties(true, "10.1.1.1", 53, "corp.local", null, 3000);
        Machine machine = new Machine("WS-TO", "WS-TO", InactivityBand.ACTIVE, Instant.now());

        when(timestampClient.fetchCreateTimestamp("WS-TO", "WS-TO.corp.local")).thenReturn(Optional.empty());
        when(lookupClient.lookupA("WS-TO.corp.local", props))
                .thenThrow(new DnsJavaLookupClient.DnsLookupException("Timeout/TRY_AGAIN"));

        DnsLookupResult result = service.lookupMachine(machine, props);

        assertThat(result.status()).isEqualTo("TIMEOUT");
        assertThat(result.dnsTimestamp()).isNull();
    }
}
