package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class DnsOfflineEstimateTest {

    private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");

    @Test
    void returnsNullWhenInputsAreNull() {
        assertThat(DnsOfflineEstimate.from(null, NOW)).isNull();
        assertThat(DnsOfflineEstimate.from(NOW, null)).isNull();
    }

    @Test
    void formatsLessThanOneHourAndFutureTimestamp() {
        Instant fortyFiveMinutesAgo = Instant.parse("2026-12-21T09:15:00Z");
        Instant future = Instant.parse("2026-12-21T11:00:00Z");

        assertThat(DnsOfflineEstimate.from(fortyFiveMinutesAgo, NOW).formattedElapsed())
                .isEqualTo("menos de 1 hora");
        assertThat(DnsOfflineEstimate.from(future, NOW).formattedElapsed())
                .isEqualTo("menos de 1 hora");
    }

    @Test
    void formatsHoursOnly() {
        assertThat(DnsOfflineEstimate.from(Instant.parse("2026-12-21T09:00:00Z"), NOW).formattedElapsed())
                .isEqualTo("1 hora");
        assertThat(DnsOfflineEstimate.from(Instant.parse("2026-12-21T05:00:00Z"), NOW).formattedElapsed())
                .isEqualTo("5 horas");
    }

    @Test
    void formatsExactDays() {
        assertThat(DnsOfflineEstimate.from(Instant.parse("2026-12-20T10:00:00Z"), NOW).formattedElapsed())
                .isEqualTo("1 dia");
        assertThat(DnsOfflineEstimate.from(Instant.parse("2026-12-18T10:00:00Z"), NOW).formattedElapsed())
                .isEqualTo("3 dias");
    }

    @Test
    void formatsDaysAndHours() {
        assertThat(DnsOfflineEstimate.from(Instant.parse("2026-12-20T09:00:00Z"), NOW).formattedElapsed())
                .isEqualTo("1 dia e 1 hora");
        assertThat(DnsOfflineEstimate.from(Instant.parse("2026-12-09T06:00:00Z"), NOW).formattedElapsed())
                .isEqualTo("12 dias e 4 horas");
    }
}
