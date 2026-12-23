package com.parkpulse.integration.orchestration;

import static org.assertj.core.api.Assertions.assertThat;

import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncRun;
import com.parkpulse.domain.SyncStatus;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.repository.SourceRecordRepository;
import com.parkpulse.repository.SyncRunRepository;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.camel.CamelContext;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.test.spring.junit5.CamelSpringBootTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ActiveProfiles;

@CamelSpringBootTest
@SpringBootTest
@ActiveProfiles("test")
class SyncOrchestratorRouteTest {

    @Autowired
    private CamelContext camelContext;

    @Autowired
    private ProducerTemplate producerTemplate;

    @Autowired
    private MachineRepository machineRepository;

    @Autowired
    private SourceRecordRepository sourceRecordRepository;

    @Autowired
    private SyncRunRepository syncRunRepository;

    @Autowired
    private SyncExecutionGuard syncExecutionGuard;

    private static final AtomicBoolean FAIL_AD_SOURCE = new AtomicBoolean(false);
    private static final AtomicInteger AD_ATTEMPTS = new AtomicInteger(0);
    private static final AtomicBoolean ENABLE_TEST_SOURCES = new AtomicBoolean(false);

    @BeforeEach
    void setUp() {
        cleanDatabase();
        syncExecutionGuard.release();
        FAIL_AD_SOURCE.set(false);
        AD_ATTEMPTS.set(0);
        ENABLE_TEST_SOURCES.set(false);
    }

    @AfterEach
    void tearDown() {
        syncExecutionGuard.release();
        cleanDatabase();
    }

    private void cleanDatabase() {
        sourceRecordRepository.deleteAll();
        machineRepository.deleteAll();
        syncRunRepository.deleteAll();
    }

    @Test
    void shouldNotRegisterTimerRouteWhenScheduleIsDisabled() {
        assertThat(camelContext.getRoute(SyncOrchestratorRoute.ROUTE_ID_TIMER)).isNull();
        assertThat(camelContext.getRoute(SyncOrchestratorRoute.ROUTE_ID_ORCHESTRATOR)).isNotNull();
        assertThat(camelContext.getRoute(SyncOrchestratorRoute.ROUTE_ID_RECONCILE)).isNotNull();
        assertThat(camelContext.getRoute(SyncOrchestratorRoute.ROUTE_ID_DLQ)).isNotNull();
    }

    @Test
    void shouldHandleSyncAllGracefullyWhenNoSourcesAreEnabled() {
        ENABLE_TEST_SOURCES.set(false);

        producerTemplate.sendBody(SyncOrchestratorRoute.DIRECT_SYNC_ALL, null);

        assertThat(machineRepository.findAll()).isEmpty();
        assertThat(syncRunRepository.findAll()).isEmpty();
    }

    @Test
    void shouldFanOutInParallelAndReconcileAllHealthySources() {
        ENABLE_TEST_SOURCES.set(true);

        producerTemplate.sendBody(SyncOrchestratorRoute.DIRECT_SYNC_ALL, null);

        assertThat(machineRepository.findAll()).hasSize(2);
        assertThat(sourceRecordRepository.findAll()).hasSize(2);
        assertThat(syncRunRepository.findAll()).isEmpty();
    }

    @Test
    void shouldCleanupOrphanMachinesDuringSyncAll() {
        ENABLE_TEST_SOURCES.set(false);
        machineRepository.save(new com.parkpulse.domain.Machine(
                "ORPHAN-01", "ORPHAN-01", com.parkpulse.domain.InactivityBand.ACTIVE,
                Instant.parse("2026-12-17T10:00:00Z")));
        assertThat(machineRepository.findAll()).hasSize(1);

        producerTemplate.sendBody(SyncOrchestratorRoute.DIRECT_SYNC_ALL, null);

        assertThat(machineRepository.findAll()).isEmpty();
    }

    @Test
    void shouldIsolateFailingSourceViaRetriesAndDeadLetterChannelWithoutBlockingHealthySource() {
        ENABLE_TEST_SOURCES.set(true);
        FAIL_AD_SOURCE.set(true);

        producerTemplate.sendBody(SyncOrchestratorRoute.DIRECT_SYNC_ALL, null);

        // 1 initial attempt + 2 redeliveries configured in application-test.yml
        assertThat(AD_ATTEMPTS.get()).isEqualTo(3);

        // Healthy GLPI source still reconciled normally
        assertThat(machineRepository.findAll()).hasSize(1);
        assertThat(sourceRecordRepository.findAll())
                .hasSize(1)
                .allMatch(record -> record.getSourceType() == SourceType.GLPI);

        // Failure recorded in SyncRun via DLQ
        List<SyncRun> runs = syncRunRepository.findAll();
        assertThat(runs).hasSize(1);
        SyncRun failedRun = runs.getFirst();
        assertThat(failedRun.getSourceType()).isEqualTo(SourceType.AD);
        assertThat(failedRun.getStatus()).isEqualTo(SyncStatus.FAILED);
        assertThat(failedRun.getProcessedCount()).isZero();
        assertThat(failedRun.getErrorCount()).isEqualTo(1);
        assertThat(failedRun.getErrorSummary()).contains("AD timeout");
    }

    @Test
    void shouldSkipConcurrentSyncAllWhenAlreadyRunning() {
        ENABLE_TEST_SOURCES.set(true);
        assertThat(syncExecutionGuard.tryAcquire()).isTrue();

        producerTemplate.sendBody(SyncOrchestratorRoute.DIRECT_SYNC_ALL, null);

        assertThat(AD_ATTEMPTS.get()).isZero();
        assertThat(machineRepository.findAll()).isEmpty();
        assertThat(syncExecutionGuard.isRunning()).isTrue();

        syncExecutionGuard.release();

        producerTemplate.sendBody(SyncOrchestratorRoute.DIRECT_SYNC_ALL, null);

        assertThat(machineRepository.findAll()).hasSize(2);
        assertThat(syncExecutionGuard.isRunning()).isFalse();
    }

    @TestConfiguration
    static class TestSourcesConfig {

        @Bean
        SyncSourceEndpoint testAdEndpoint() {
            return new SyncSourceEndpoint() {
                @Override
                public SourceType sourceType() {
                    return SourceType.AD;
                }

                @Override
                public String endpointUri() {
                    return "direct:test-collect-ad";
                }

                @Override
                public boolean enabled() {
                    return ENABLE_TEST_SOURCES.get();
                }
            };
        }

        @Bean
        SyncSourceEndpoint testGlpiEndpoint() {
            return new SyncSourceEndpoint() {
                @Override
                public SourceType sourceType() {
                    return SourceType.GLPI;
                }

                @Override
                public String endpointUri() {
                    return "direct:test-collect-glpi";
                }

                @Override
                public boolean enabled() {
                    return ENABLE_TEST_SOURCES.get();
                }
            };
        }

        @Bean
        RouteBuilder testSourceRoutes() {
            return new RouteBuilder() {
                @Override
                public void configure() {
                    from("direct:test-collect-ad")
                            .setHeader(SyncOrchestratorRoute.HEADER_SOURCE_TYPE, constant(SourceType.AD))
                            .process(exchange -> {
                                AD_ATTEMPTS.incrementAndGet();
                                if (FAIL_AD_SOURCE.get()) {
                                    throw new IllegalStateException("AD timeout");
                                }
                                exchange.getIn().setBody(AssetSnapshot.of(
                                        SourceType.AD,
                                        "PC-AD-01",
                                        "pc-ad-01.corp.local",
                                        "SN-AD-01",
                                        "AA:BB:CC:DD:EE:01",
                                        "Windows 11",
                                        "ENABLED",
                                        Instant.parse("2026-12-17T10:00:00Z"),
                                        "{}"));
                            })
                            .to(SyncOrchestratorRoute.DIRECT_RECONCILE);

                    from("direct:test-collect-glpi")
                            .setHeader(SyncOrchestratorRoute.HEADER_SOURCE_TYPE, constant(SourceType.GLPI))
                            .process(exchange -> exchange.getIn().setBody(AssetSnapshot.of(
                                    SourceType.GLPI,
                                    "PC-GLPI-01",
                                    "pc-glpi-01.corp.local",
                                    "SN-GLPI-01",
                                    "AA:BB:CC:DD:EE:02",
                                    "Ubuntu 24.04",
                                    "ACTIVE",
                                    Instant.parse("2026-12-17T11:00:00Z"),
                                    "{}")))
                            .to(SyncOrchestratorRoute.DIRECT_RECONCILE);
                }
            };
        }
    }
}
