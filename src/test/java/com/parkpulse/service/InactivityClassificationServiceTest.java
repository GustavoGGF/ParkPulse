package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.parkpulse.config.InactivityProperties;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InactivityClassificationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-17T15:00:00Z");

    private Clock fixedClock;
    private InactivityClassificationService service;

    @BeforeEach
    void setUp() {
        fixedClock = Clock.fixed(NOW, ZoneOffset.UTC);
        service = new InactivityClassificationService(new InactivityProperties(30, 60, 90), fixedClock);
    }

    @Test
    void shouldClassifyExactBoundariesWithDefaultThresholds() {
        assertThat(service.classify(NOW)).isEqualTo(InactivityBand.ACTIVE);
        assertThat(service.classify(NOW.minus(30, ChronoUnit.DAYS))).isEqualTo(InactivityBand.ACTIVE);
        assertThat(service.classify(NOW.minus(31, ChronoUnit.DAYS))).isEqualTo(InactivityBand.WARNING);
        assertThat(service.classify(NOW.minus(60, ChronoUnit.DAYS))).isEqualTo(InactivityBand.WARNING);
        assertThat(service.classify(NOW.minus(61, ChronoUnit.DAYS))).isEqualTo(InactivityBand.INACTIVE);
        assertThat(service.classify(NOW.minus(90, ChronoUnit.DAYS))).isEqualTo(InactivityBand.INACTIVE);
        assertThat(service.classify(NOW.minus(91, ChronoUnit.DAYS))).isEqualTo(InactivityBand.CRITICAL);
    }

    @Test
    void shouldTreatFutureTimestampAsActiveAndRejectNull() {
        assertThat(service.classify(NOW.plus(2, ChronoUnit.DAYS))).isEqualTo(InactivityBand.ACTIVE);
        assertThatThrownBy(() -> service.classify(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void shouldRespectCustomConfiguredThresholds() {
        InactivityClassificationService customService =
                new InactivityClassificationService(new InactivityProperties(15, 30, 45), fixedClock);

        assertThat(customService.classify(NOW.minus(15, ChronoUnit.DAYS))).isEqualTo(InactivityBand.ACTIVE);
        assertThat(customService.classify(NOW.minus(16, ChronoUnit.DAYS))).isEqualTo(InactivityBand.WARNING);
        assertThat(customService.classify(NOW.minus(31, ChronoUnit.DAYS))).isEqualTo(InactivityBand.INACTIVE);
        assertThat(customService.classify(NOW.minus(46, ChronoUnit.DAYS))).isEqualTo(InactivityBand.CRITICAL);
    }

    @Test
    void shouldUseMostRecentSourceRecordWhenDatesDiverge() {
        Machine machine = new Machine("PC-01", "PC-01", InactivityBand.CRITICAL, NOW.minus(95, ChronoUnit.DAYS));
        SourceRecord adOld = new SourceRecord(
                machine, SourceType.AD, "ENABLED", NOW.minus(95, ChronoUnit.DAYS), "{}", NOW);
        SourceRecord meshRecent = new SourceRecord(
                machine, SourceType.MESHCENTRAL, "ONLINE", NOW.minus(2, ChronoUnit.DAYS), "{}", NOW);
        SourceRecord glpiWarning = new SourceRecord(
                machine, SourceType.GLPI, "ACTIVE", NOW.minus(45, ChronoUnit.DAYS), "{}", NOW);
        SourceRecord dnsCritical = new SourceRecord(
                machine, SourceType.DNS, "RESOLVED", NOW.minus(120, ChronoUnit.DAYS), "{}", NOW);

        assertThat(service.classifyFromRecords(List.of(adOld, meshRecent), NOW.minus(95, ChronoUnit.DAYS)))
                .isEqualTo(InactivityBand.ACTIVE);
        assertThat(service.classifyFromRecords(List.of(adOld, glpiWarning), NOW.minus(95, ChronoUnit.DAYS)))
                .isEqualTo(InactivityBand.WARNING);
        assertThat(service.classifyFromRecords(List.of(adOld, dnsCritical), NOW.minus(120, ChronoUnit.DAYS)))
                .isEqualTo(InactivityBand.CRITICAL);
        assertThat(service.classifyFromRecords(List.of(), NOW.minus(65, ChronoUnit.DAYS)))
                .isEqualTo(InactivityBand.INACTIVE);
        assertThat(service.classifyFromRecords(null, NOW.minus(10, ChronoUnit.DAYS)))
                .isEqualTo(InactivityBand.ACTIVE);
    }
}
