package com.parkpulse.integration.dns;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DnsPropertiesTest {

    @Test
    void normalizesDefaultZoneAndParsesSubnets() {
        DnsProperties props = new DnsProperties(
                true, "192.168.1.10", 53, ".corp.local.", "192.168.1.0/24, , 10.0.0.0/24", 3000);

        assertThat(props.isConfigured()).isTrue();
        assertThat(props.normalizedDefaultZone()).isEqualTo("corp.local");
        assertThat(props.parsedReverseSubnets()).containsExactly("192.168.1.0/24", "10.0.0.0/24");
    }

    @Test
    void handlesBlankAndNullValues() {
        DnsProperties blank = new DnsProperties(false, "  ", 53, "  ", "  ", 3000);
        DnsProperties nulled = new DnsProperties(false, null, 53, ".", null, 3000);

        assertThat(blank.isConfigured()).isFalse();
        assertThat(blank.normalizedDefaultZone()).isNull();
        assertThat(blank.parsedReverseSubnets()).isEmpty();
        assertThat(nulled.isConfigured()).isFalse();
        assertThat(nulled.normalizedDefaultZone()).isNull();
        assertThat(nulled.parsedReverseSubnets()).isEmpty();
    }
}
