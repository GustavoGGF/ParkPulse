package com.parkpulse.integration.dns;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.service.DnsConnectorConfigService;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.apache.camel.EndpointInject;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.builder.AdviceWith;
import org.apache.camel.builder.RouteBuilder;
import org.apache.camel.component.mock.MockEndpoint;
import org.apache.camel.spring.boot.CamelAutoConfiguration;
import org.apache.camel.test.spring.junit5.CamelSpringBootTest;
import org.apache.camel.test.spring.junit5.UseAdviceWith;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@CamelSpringBootTest
@UseAdviceWith
@ImportAutoConfiguration(CamelAutoConfiguration.class)
@SpringBootTest(
        classes = {
            DnsConnectorRoute.class,
            DnsMachineLookupService.class,
            DnsSnapshotMapper.class,
            DnsConnectorRouteTest.TestConfig.class
        },
        properties = {
            "camel.springboot.main-run-controller=false"
        })
class DnsConnectorRouteTest {

    @TestConfiguration
    static class TestConfig {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }

        @Bean
        Clock clock() {
            return Clock.fixed(Instant.parse("2026-12-18T12:00:00Z"), ZoneOffset.UTC);
        }

        @Bean
        RouteBuilder reconcileStubRoute() {
            return new RouteBuilder() {
                @Override
                public void configure() {
                    from(SyncOrchestratorRoute.DIRECT_RECONCILE)
                            .routeId("stub-reconcile")
                            .to("mock:reconcile");
                }
            };
        }
    }

    @Autowired
    private org.apache.camel.CamelContext camelContext;

    @Autowired
    private ProducerTemplate producerTemplate;

    @EndpointInject("mock:reconcile")
    private MockEndpoint mockReconcile;

    @MockitoBean
    private DnsConnectorConfigService configService;

    @MockitoBean
    private DnsLookupClient lookupClient;

    @MockitoBean
    private AdDnsTimestampClient adDnsTimestampClient;

    @MockitoBean
    private MachineRepository machineRepository;

    @BeforeEach
    void setup() throws Exception {
        if (!camelContext.isStarted()) {
            AdviceWith.adviceWith(camelContext, DnsConnectorRoute.ROUTE_ID_DNS_SYNC, a -> { });
            camelContext.start();
        }
        mockReconcile.reset();
    }

    @Test
    void performsForwardAAndReversePtrAndPublishesSnapshots() throws Exception {
        DnsProperties props = new DnsProperties(true, "192.168.1.10", 53, "corp.local", null, 3000);
        when(configService.resolveRuntimeSettings()).thenReturn(Optional.of(props));

        Machine m1 = new Machine("WS-01", "WS-01", InactivityBand.ACTIVE, Instant.now());
        when(machineRepository.findAll()).thenReturn(List.of(m1));
        when(lookupClient.lookupA("WS-01.corp.local", props)).thenReturn(List.of("192.168.1.50"));
        when(lookupClient.lookupPtr("192.168.1.50", props)).thenReturn(List.of("ws-01.corp.local"));

        mockReconcile.expectedMessageCount(1);
        producerTemplate.sendBody(DnsConnectorRoute.DIRECT_SYNC_DNS, null);

        mockReconcile.assertIsSatisfied();
        AssetSnapshot snapshot = mockReconcile.getExchanges().getFirst().getIn().getBody(AssetSnapshot.class);
        assertThat(snapshot.sourceType()).isEqualTo(SourceType.DNS);
        assertThat(snapshot.normalizedHostname()).isEqualTo("WS-01");
        assertThat(snapshot.sourceStatus()).isEqualTo("RESOLVED");
    }

    @Test
    void handlesTimeoutAndOrphanPtrDuringReverseSubnetScan() throws Exception {
        DnsProperties props = new DnsProperties(true, "192.168.1.10", 53, "corp.local", "192.168.1.200/31", 3000);
        when(configService.resolveRuntimeSettings()).thenReturn(Optional.of(props));

        Machine m1 = new Machine("WS-TIMEOUT", "WS-TIMEOUT", InactivityBand.ACTIVE, Instant.now());
        when(machineRepository.findAll()).thenReturn(List.of(m1));
        when(lookupClient.lookupA("WS-TIMEOUT.corp.local", props))
                .thenThrow(new DnsJavaLookupClient.DnsLookupException("Timeout/TRY_AGAIN"));
        when(lookupClient.lookupPtr("192.168.1.200", props)).thenReturn(List.of("orphan-host.corp.local"));
        when(lookupClient.lookupPtr("192.168.1.201", props)).thenReturn(List.of());

        mockReconcile.expectedMessageCount(2);
        producerTemplate.sendBody(DnsConnectorRoute.DIRECT_SYNC_DNS, null);

        mockReconcile.assertIsSatisfied();
        AssetSnapshot timeoutSnap = mockReconcile.getExchanges().get(0).getIn().getBody(AssetSnapshot.class);
        AssetSnapshot orphanSnap = mockReconcile.getExchanges().get(1).getIn().getBody(AssetSnapshot.class);
        assertThat(timeoutSnap.sourceStatus()).isEqualTo("TIMEOUT");
        assertThat(orphanSnap.sourceStatus()).isEqualTo("ORPHAN_PTR");
        assertThat(orphanSnap.normalizedHostname()).isEqualTo("ORPHAN-HOST");
    }

    @Test
    void publishesNothingWhenConnectorIsDisabled() throws Exception {
        when(configService.resolveRuntimeSettings()).thenReturn(Optional.empty());
        mockReconcile.expectedMessageCount(0);

        producerTemplate.sendBody(DnsConnectorRoute.DIRECT_SYNC_DNS, null);

        mockReconcile.assertIsSatisfied();
    }

    @Test
    void handlesNotFoundAndMismatchedPtrAsOrphan() throws Exception {
        DnsProperties props = new DnsProperties(true, "192.168.1.10", 53, "corp.local", null, 3000);
        when(configService.resolveRuntimeSettings()).thenReturn(Optional.of(props));

        Machine notFoundMachine = new Machine("WS-404", "WS-404", InactivityBand.ACTIVE, Instant.now());
        Machine mismatchMachine = new Machine("WS-02", "WS-02", InactivityBand.ACTIVE, Instant.now());
        when(machineRepository.findAll()).thenReturn(List.of(notFoundMachine, mismatchMachine));
        when(lookupClient.lookupA("WS-404.corp.local", props)).thenReturn(List.of());
        when(lookupClient.lookupA("WS-02.corp.local", props)).thenReturn(List.of("192.168.1.55"));
        when(lookupClient.lookupPtr("192.168.1.55", props)).thenReturn(List.of("other-host.corp.local"));

        mockReconcile.expectedMessageCount(2);
        producerTemplate.sendBody(DnsConnectorRoute.DIRECT_SYNC_DNS, null);

        mockReconcile.assertIsSatisfied();
        assertThat(mockReconcile.getExchanges().get(0).getIn().getBody(AssetSnapshot.class).sourceStatus())
                .isEqualTo("NOT_FOUND");
        assertThat(mockReconcile.getExchanges().get(1).getIn().getBody(AssetSnapshot.class).sourceStatus())
                .isEqualTo("ORPHAN_PTR");
    }

    @Test
    void expandIpv4CidrValidatesBoundsAndFormats() {
        assertThat(DnsConnectorRoute.expandIpv4Cidr("192.168.1.0/30")).hasSize(4);
        assertThat(DnsConnectorRoute.expandIpv4Cidr("192.168.1.0/16")).isEmpty();
        assertThat(DnsConnectorRoute.expandIpv4Cidr("invalid")).isEmpty();
        assertThat(DnsConnectorRoute.expandIpv4Cidr("999.168.1.0/30")).isEmpty();
    }

    @Test
    void handlesNonTimeoutLookupErrorStatus() throws Exception {
        DnsProperties props = new DnsProperties(true, "192.168.1.10", 53, "corp.local", null, 3000);
        when(configService.resolveRuntimeSettings()).thenReturn(Optional.of(props));

        Machine errMachine = new Machine("WS-ERR", "WS-ERR", InactivityBand.ACTIVE, Instant.now());
        when(machineRepository.findAll()).thenReturn(List.of(errMachine));
        when(lookupClient.lookupA("WS-ERR.corp.local", props))
                .thenThrow(new DnsJavaLookupClient.DnsLookupException("Socket failure"));

        mockReconcile.expectedMessageCount(1);
        producerTemplate.sendBody(DnsConnectorRoute.DIRECT_SYNC_DNS, null);

        mockReconcile.assertIsSatisfied();
        assertThat(mockReconcile.getExchanges().getFirst().getIn().getBody(AssetSnapshot.class).sourceStatus())
                .isEqualTo("ERROR");
    }

    @Test
    void usesMachineFqdnWhenPresentAndExposesEndpointMetadata() throws Exception {
        DnsProperties props = new DnsProperties(true, "192.168.1.10", 53, null, null, 3000);
        when(configService.resolveRuntimeSettings()).thenReturn(Optional.of(props));
        when(configService.isEnabled()).thenReturn(true);

        Machine m = new Machine("WS-03", "WS-03", InactivityBand.ACTIVE, Instant.now());
        when(machineRepository.findAll()).thenReturn(List.of(m));
        when(lookupClient.lookupA("WS-03", props)).thenReturn(List.of("10.1.1.3"));
        when(lookupClient.lookupPtr("10.1.1.3", props)).thenReturn(List.of("ws-03.custom.local"));

        mockReconcile.expectedMessageCount(1);
        producerTemplate.sendBody(DnsConnectorRoute.DIRECT_SYNC_DNS, null);

        mockReconcile.assertIsSatisfied();
        DnsConnectorRoute route = camelContext.getRegistry().lookupByNameAndType("dnsConnectorRoute", DnsConnectorRoute.class);
        assertThat(route.sourceType()).isEqualTo(SourceType.DNS);
        assertThat(route.endpointUri()).isEqualTo(DnsConnectorRoute.DIRECT_SYNC_DNS);
        assertThat(route.enabled()).isTrue();
    }
}