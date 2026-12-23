package com.parkpulse.integration.orchestration;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SyncExecutionGuardTest {

    @Test
    void shouldAcquireAndReleaseSingleFlightLock() {
        SyncExecutionGuard guard = new SyncExecutionGuard();

        assertThat(guard.isRunning()).isFalse();
        assertThat(guard.tryAcquire()).isTrue();
        assertThat(guard.isRunning()).isTrue();
        assertThat(guard.tryAcquire()).isFalse();

        guard.release();

        assertThat(guard.isRunning()).isFalse();
        assertThat(guard.tryAcquire()).isTrue();
    }
}
