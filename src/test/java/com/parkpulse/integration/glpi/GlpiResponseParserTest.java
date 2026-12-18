package com.parkpulse.integration.glpi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

class GlpiResponseParserTest {

    private final GlpiResponseParser parser = new GlpiResponseParser(new ObjectMapper());

    @Test
    void shouldExtractSessionToken() {
        String token = parser.extractSessionToken("{\"session_token\":\"abc123xyz\"}");
        assertThat(token).isEqualTo("abc123xyz");
    }

    @Test
    void shouldThrowWhenSessionTokenIsMissingOrInvalid() {
        assertThatThrownBy(() -> parser.extractSessionToken(null))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> parser.extractSessionToken("{\"other\":\"value\"}"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> parser.extractSessionToken("{invalid-json"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldParseComputerArray() {
        String json = """
                [
                  {
                    "id": 10,
                    "name": "pc-fin-01",
                    "serial": "SN-001",
                    "is_deleted": 0,
                    "last_inventory_update": "2026-12-18 09:00:00",
                    "date_mod": "2026-12-18 08:00:00"
                  },
                  {
                    "id": 11,
                    "name": "pc-fin-02",
                    "serial": null,
                    "is_deleted": 1,
                    "last_inventory_update": null,
                    "date_mod": "2026-12-17 14:30:00"
                  }
                ]
                """;

        List<GlpiComputerEntry> entries = parser.parseComputers(json);
        assertThat(entries).hasSize(2);
        assertThat(entries.get(0).id()).isEqualTo(10L);
        assertThat(entries.get(0).name()).isEqualTo("pc-fin-01");
        assertThat(entries.get(0).serial()).isEqualTo("SN-001");
        assertThat(entries.get(0).deleted()).isFalse();
        assertThat(entries.get(0).lastInventoryUpdate()).isEqualTo("2026-12-18 09:00:00");
        assertThat(entries.get(0).rawJson()).contains("pc-fin-01");

        assertThat(entries.get(1).id()).isEqualTo(11L);
        assertThat(entries.get(1).deleted()).isTrue();
        assertThat(entries.get(1).serial()).isNull();
        assertThat(entries.get(1).dateMod()).isEqualTo("2026-12-17 14:30:00");
    }

    @Test
    void shouldReturnEmptyListForBlankPayloadAndRejectNonArray() {
        assertThat(parser.parseComputers(null)).isEmpty();
        assertThat(parser.parseComputers("   ")).isEmpty();
        assertThatThrownBy(() -> parser.parseComputers("{\"id\":1}"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> parser.parseComputers("[invalid"))
                .isInstanceOf(IllegalStateException.class);
    }
}