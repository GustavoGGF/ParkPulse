package com.parkpulse.integration.orchestration;

import static org.assertj.core.api.Assertions.assertThat;

import org.apache.camel.CamelContext;
import org.apache.camel.test.spring.junit5.CamelSpringBootTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@CamelSpringBootTest
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
    "parkpulse.sync.schedule.enabled=true",
    "parkpulse.sync.schedule.period-ms=60000",
    "parkpulse.sync.schedule.delay-ms=60000"
})
class SyncOrchestratorTimerEnabledTest {

    @Autowired
    private CamelContext camelContext;

    @Test
    void shouldRegisterTimerRouteWhenScheduleIsEnabled() {
        assertThat(camelContext.getRoute(SyncOrchestratorRoute.ROUTE_ID_TIMER)).isNotNull();
    }
}
