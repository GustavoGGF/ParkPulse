package com.parkpulse.integration.ad;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AdAccountStatusResolverTest {

    @Test
    void shouldResolveActiveDisabledAndUnknownStatuses() {
        assertThat(AdAccountStatusResolver.resolve("4096")).isEqualTo("ACTIVE");
        assertThat(AdAccountStatusResolver.resolve("4098")).isEqualTo("DISABLED");
        assertThat(AdAccountStatusResolver.resolve("514")).isEqualTo("DISABLED");
        assertThat(AdAccountStatusResolver.resolve(null)).isEqualTo("UNKNOWN");
        assertThat(AdAccountStatusResolver.resolve(" ")).isEqualTo("UNKNOWN");
        assertThat(AdAccountStatusResolver.resolve("abc")).isEqualTo("UNKNOWN");
    }
}
