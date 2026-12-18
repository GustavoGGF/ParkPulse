package com.parkpulse.integration.glpi;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class GlpiTimestampParserTest {

    @Test
    void shouldParseGlpiUtcFormat() {
        Instant parsed = GlpiTimestampParser.parse("2026-12-18 10:15:30");
        assertThat(parsed).isEqualTo(Instant.parse("2026-12-18T10:15:30Z"));
    }

    @Test
    void shouldParseIso8601Fallback() {
        Instant parsed = GlpiTimestampParser.parse("2026-12-18T10:15:30Z");
        assertThat(parsed).isEqualTo(Instant.parse("2026-12-18T10:15:30Z"));
    }

    @Test
    void shouldReturnNullForBlankOrInvalidTimestamps() {
        assertThat(GlpiTimestampParser.parse(null)).isNull();
        assertThat(GlpiTimestampParser.parse("   ")).isNull();
        assertThat(GlpiTimestampParser.parse("not-a-timestamp")).isNull();
    }
}