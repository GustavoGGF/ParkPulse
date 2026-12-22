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

    @Test
    void computesEffectiveWinrmPort() {
        DnsProperties custom = new DnsProperties(true, "10.1.1.1", 53, "corp.local", null, 3000, true, 5999, true, null, null, true);
        DnsProperties httpsDefault = new DnsProperties(true, "10.1.1.1", 53, "corp.local", null, 3000, true, 0, true, null, null, true);
        DnsProperties httpDefault = new DnsProperties(true, "10.1.1.1", 53, "corp.local", null, 3000, true, 0, false, null, null, true);

        assertThat(custom.effectiveWinrmPort()).isEqualTo(5999);
        assertThat(httpsDefault.effectiveWinrmPort()).isEqualTo(5986);
        assertThat(httpDefault.effectiveWinrmPort()).isEqualTo(5985);
    }
}
