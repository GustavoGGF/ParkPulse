package com.parkpulse.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class SourceRecordTest {

    @Test
    void shouldCreateAndRefreshSourceRecord() {
        Instant initial = Instant.parse("2026-12-01T10:00:00Z");
        Machine machine = new Machine("PC-TI-02", "PC-TI-02", InactivityBand.ACTIVE, initial);
        SourceRecord record = new SourceRecord(
                machine,
                SourceType.AD,
                "ENABLED",
                initial,
                "{\"os\":\"Windows 11\"}",
                initial);

        assertThat(record.getId()).isNull();
        assertThat(record.getMachine()).isSameAs(machine);
        assertThat(record.getSourceType()).isEqualTo(SourceType.AD);
        assertThat(record.getSourceStatus()).isEqualTo("ENABLED");
        assertThat(record.getLastSeenAt()).isEqualTo(initial);
        assertThat(record.getRawPayload()).isEqualTo("{\"os\":\"Windows 11\"}");
        assertThat(record.getCreatedAt()).isEqualTo(initial);
        assertThat(record.getUpdatedAt()).isEqualTo(initial);

        Instant refreshedAt = Instant.parse("2026-12-15T08:30:00Z");
        record.refreshSnapshot("DISABLED", refreshedAt, "{\"os\":\"Windows 11\",\"disabled\":true}", refreshedAt);

        assertThat(record.getSourceStatus()).isEqualTo("DISABLED");
        assertThat(record.getLastSeenAt()).isEqualTo(refreshedAt);
        assertThat(record.getRawPayload()).isEqualTo("{\"os\":\"Windows 11\",\"disabled\":true}");
        assertThat(record.getUpdatedAt()).isEqualTo(refreshedAt);
        assertThat(record.getCreatedAt()).isEqualTo(initial);
    }
}
