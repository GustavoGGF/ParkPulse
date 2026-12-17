package com.parkpulse.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class InactivityPropertiesTest {

    @Test
    void shouldCreatePropertiesWhenThresholdsAreStrictlyIncreasing() {
        InactivityProperties properties = new InactivityProperties(30, 60, 90);

        assertThat(properties.warningDays()).isEqualTo(30);
        assertThat(properties.inactiveDays()).isEqualTo(60);
        assertThat(properties.criticalDays()).isEqualTo(90);
    }

    @Test
    void shouldRejectInvalidThresholds() {
        assertThatThrownBy(() -> new InactivityProperties(0, 60, 90))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InactivityProperties(-1, 60, 90))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InactivityProperties(30, 30, 90))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InactivityProperties(30, 60, 60))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
