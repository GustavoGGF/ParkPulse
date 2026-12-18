package com.parkpulse.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class DivergencePropertiesTest {

    @Test
    void shouldAcceptPositiveDnsStaleDays() {
        DivergenceProperties properties = new DivergenceProperties(90);
        assertThat(properties.dnsStaleDays()).isEqualTo(90);
    }

    @Test
    void shouldRejectZeroOrNegativeDnsStaleDays() {
        assertThatThrownBy(() -> new DivergenceProperties(0))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("dnsStaleDays");
        assertThatThrownBy(() -> new DivergenceProperties(-5))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("dnsStaleDays");
    }
}
