package com.parkpulse.integration.ad;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class AdFileTimeConverterTest {

    @Test
    void shouldConvertValidWindowsFileTimeToInstant() {
        // 2026-01-15T12:00:00Z -> epoch 1768478400s -> FILETIME (1768478400 + 11644473600) * 10_000_000
        String fileTime = "134129520000000000";
        Instant result = AdFileTimeConverter.toInstant(fileTime);
        assertThat(result).isEqualTo(Instant.parse("2026-01-15T12:00:00Z"));
    }

    @Test
    void shouldReturnNullForNullBlankZeroSentinelOrInvalid() {
        assertThat(AdFileTimeConverter.toInstant(null)).isNull();
        assertThat(AdFileTimeConverter.toInstant("  ")).isNull();
        assertThat(AdFileTimeConverter.toInstant("0")).isNull();
        assertThat(AdFileTimeConverter.toInstant("-10")).isNull();
        assertThat(AdFileTimeConverter.toInstant(String.valueOf(Long.MAX_VALUE))).isNull();
        assertThat(AdFileTimeConverter.toInstant("not-a-number")).isNull();
    }
}
