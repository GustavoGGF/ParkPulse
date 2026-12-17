package com.parkpulse.integration.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class SyncOrchestrationPropertiesTest {

    @Test
    void shouldCreateValidPropertiesAndNormalizeExtraEndpoints() {
        var schedule = new SyncOrchestrationProperties.Schedule(true, 60_000L, 5_000L);
        var retry = new SyncOrchestrationProperties.Retry(3, 1_000L, 2.0, 10_000L);
        var props = new SyncOrchestrationProperties(
                schedule,
                retry,
                Arrays.asList(" direct:extra-a ", "", null, "direct:extra-a", "direct:extra-b"));

        assertThat(props.schedule().enabled()).isTrue();
        assertThat(props.retry().maximumRedeliveries()).isEqualTo(3);
        assertThat(props.extraSourceEndpoints()).containsExactly("direct:extra-a", "direct:extra-b");
    }

    @Test
    void shouldApplyDefaultsWhenOptionalNestedRecordsAreNull() {
        var props = new SyncOrchestrationProperties(null, null, null);

        assertThat(props.schedule().enabled()).isFalse();
        assertThat(props.schedule().periodMs()).isEqualTo(900_000L);
        assertThat(props.retry().maximumRedeliveries()).isEqualTo(3);
        assertThat(props.extraSourceEndpoints()).isEmpty();
    }

    @Test
    void shouldRejectInvalidScheduleValues() {
        assertThatThrownBy(() -> new SyncOrchestrationProperties.Schedule(false, 0L, 0L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SyncOrchestrationProperties.Schedule(false, 1_000L, -1L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldRejectInvalidRetryValues() {
        assertThatThrownBy(() -> new SyncOrchestrationProperties.Retry(-1, 100L, 2.0, 500L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SyncOrchestrationProperties.Retry(1, -10L, 2.0, 500L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SyncOrchestrationProperties.Retry(1, 100L, 0.5, 500L))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SyncOrchestrationProperties.Retry(1, 500L, 2.0, 100L))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldExposeEmptyListWhenExtraEndpointsIsEmpty() {
        var props = new SyncOrchestrationProperties(
                new SyncOrchestrationProperties.Schedule(false, 10_000L, 0L),
                new SyncOrchestrationProperties.Retry(0, 0L, 1.0, 0L),
                List.of());

        assertThat(props.extraSourceEndpoints()).isEmpty();
    }
}
