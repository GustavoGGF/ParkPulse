package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class GlpiMachineUrlBuilderTest {

    private final GlpiMachineUrlBuilder builder = new GlpiMachineUrlBuilder(new ObjectMapper());

    @ParameterizedTest
    @CsvSource({
        "https://glpi.corp.local, https://glpi.corp.local/front/computer.form.php?id=161",
        "https://glpi.corp.local///, https://glpi.corp.local/front/computer.form.php?id=161",
        "https://glpi.corp.local/glpi/, https://glpi.corp.local/glpi/front/computer.form.php?id=161",
        "https://glpi.corp.local/apirest.php, https://glpi.corp.local/front/computer.form.php?id=161",
        "https://glpi.corp.local/apirest.php/, https://glpi.corp.local/front/computer.form.php?id=161",
        "https://glpi.corp.local/glpi/APIREST.PHP, https://glpi.corp.local/glpi/front/computer.form.php?id=161",
        "https://glpi.corp.local/api.php, https://glpi.corp.local/front/computer.form.php?id=161",
        "https://glpi.corp.local/api.php/v2.1, https://glpi.corp.local/front/computer.form.php?id=161"
    })
    void buildUrlNormalizesBaseUrlAndUsesIntegerId(String baseUrl, String expected) {
        SourceRecord record = glpiRecord("{\"id\": 161, \"name\": \"PC-FIN-01\"}");

        assertThat(builder.buildUrl(baseUrl, record)).isEqualTo(expected);
    }

    @Test
    void buildUrlAcceptsNumericStringId() {
        SourceRecord record = glpiRecord("{\"id\": \" 42 \"}");

        assertThat(builder.buildUrl("https://glpi.corp.local/apirest.php", record))
                .isEqualTo("https://glpi.corp.local/front/computer.form.php?id=42");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "javascript:alert(1)", "ftp://glpi.corp.local", "https://", "///", "/apirest.php"})
    void buildUrlReturnsNullForInvalidBaseUrl(String baseUrl) {
        SourceRecord record = glpiRecord("{\"id\": 161}");

        assertThat(builder.buildUrl(baseUrl, record)).isNull();
    }

    @Test
    void buildUrlReturnsNullWhenRecordIsNull() {
        assertThat(builder.buildUrl("https://glpi.corp.local", null)).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {
        "   ",
        "not-json",
        "[]",
        "{}",
        "{\"id\": null}",
        "{\"id\": 0}",
        "{\"id\": -5}",
        "{\"id\": \"abc\"}",
        "{\"id\": \"\"}",
        "{\"id\": true}"
    })
    void buildUrlReturnsNullForInvalidOrMissingId(String payload) {
        SourceRecord record = glpiRecord(payload);

        assertThat(builder.buildUrl("https://glpi.corp.local", record)).isNull();
    }

    private SourceRecord glpiRecord(String rawPayload) {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        Machine machine = new Machine("PC-FIN-01", "PC-FIN-01", InactivityBand.ACTIVE, now);
        return new SourceRecord(machine, SourceType.GLPI, "ACTIVE", now, rawPayload, now);
    }
}
