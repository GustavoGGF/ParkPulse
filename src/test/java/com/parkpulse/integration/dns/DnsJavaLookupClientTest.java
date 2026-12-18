package com.parkpulse.integration.dns;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DnsJavaLookupClientTest {

    private final DnsJavaLookupClient client = new DnsJavaLookupClient();

    @Test
    void returnsEmptyListForBlankInputs() {
        DnsProperties props = new DnsProperties(true, "127.0.0.1", 53, "corp.local", null, 500);

        assertThat(client.lookupA(null, props)).isEmpty();
        assertThat(client.lookupA("  ", props)).isEmpty();
        assertThat(client.lookupPtr(null, props)).isEmpty();
        assertThat(client.lookupPtr("  ", props)).isEmpty();
    }

    @Test
    void testConnectionFailsWhenServerIsMissing() {
        DnsConnectionTestResult nullResult = client.testConnection(null);
        DnsConnectionTestResult blankResult = client.testConnection(
                new DnsProperties(true, " ", 53, null, null, 500));

        assertThat(nullResult.success()).isFalse();
        assertThat(blankResult.success()).isFalse();
    }

    @Test
    void throwsDnsLookupExceptionForInvalidPtrIp() {
        DnsProperties props = new DnsProperties(true, "127.0.0.1", 53, null, null, 500);

        assertThatThrownBy(() -> client.lookupPtr("not-an-ip", props))
                .isInstanceOf(DnsJavaLookupClient.DnsLookupException.class);
    }

    @Test
    void testConnectionReturnsFailureForUnreachableServer() {
        DnsProperties props = new DnsProperties(true, "127.0.0.1", 59999, "corp.local", null, 200);

        DnsConnectionTestResult result = client.testConnection(props);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).isNotBlank();
    }
}
