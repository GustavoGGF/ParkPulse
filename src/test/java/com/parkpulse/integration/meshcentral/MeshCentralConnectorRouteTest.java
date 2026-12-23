package com.parkpulse.integration.meshcentral;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.service.ReconciliationResult;
import com.parkpulse.service.ReconciliationService;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.apache.camel.CamelContext;
import org.apache.camel.EndpointInject;
import org.apache.camel.Exchange;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.builder.AdviceWith;
import org.apache.camel.component.mock.MockEndpoint;
import org.apache.camel.test.spring.junit5.CamelSpringBootTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@CamelSpringBootTest
@SpringBootTest
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
@TestPropertySource(properties = {
        "parkpulse.connectors.meshcentral.enabled=true",
        "parkpulse.connectors.meshcentral.url=wss://mesh.example.local/control.ashx",
        "parkpulse.connectors.meshcentral.auth-token=test-token",
        "parkpulse.sync.retry.maximum-redeliveries=0",
        "parkpulse.sync.retry.redelivery-delay-ms=0"
})
class MeshCentralConnectorRouteTest {

    @Autowired
    private CamelContext camelContext;

    @Autowired
    private ProducerTemplate producerTemplate;

    @Autowired
    private MeshCentralConnectorRoute route;

    @MockitoBean
    private ReconciliationService reconciliationService;

    @MockitoBean
    private MeshCentralWebSocketClient webSocketClient;

    @EndpointInject("mock:meshcentral-reconcile")
    private MockEndpoint reconcileMock;

    @EndpointInject("mock:meshcentral-dlq")
    private MockEndpoint dlqMock;

    @BeforeEach
    void resetMocks() {
        reconcileMock.reset();
        dlqMock.reset();
    }

    @Test
    void shouldExposeMetadataAndPublishOnlineAndOfflineSnapshots() throws Exception {
        assertThat(route.sourceType()).isEqualTo(SourceType.MESHCENTRAL);
        assertThat(route.endpointUri()).isEqualTo(MeshCentralConnectorRoute.DIRECT_SYNC_MESHCENTRAL);
        assertThat(route.enabled()).isTrue();
        assertThat(route.meshCentralSslClientOptions().isSsl()).isTrue();
        assertThat(route.meshCentralSslClientOptions().getKeyCertOptions()).isNull();

        String fixtureJson = """
                {
                  "action": "nodes",
                  "nodes": {
                    "mesh//default": [
                      {"_id": "node//1", "name": "pc-fin-01", "host": "pc-fin-01.corp.local", "conn": 1, "lastconnect": 1734520000000},
                      {"_id": "node//2", "name": "pc-hr-02", "conn": 0, "lastconnect": 1734510000000}
                    ]
                  }
                }
                """;

        AdviceWith.adviceWith(camelContext, MeshCentralConnectorRoute.ROUTE_ID_MESHCENTRAL_SYNC, a -> {
            a.interceptSendToEndpoint(MeshCentralConnectorRoute.DIRECT_MESHCENTRAL_WS_FETCH)
                    .skipSendToOriginalEndpoint()
                    .setBody(exchange -> fixtureJson);
            a.interceptSendToEndpoint(SyncOrchestratorRoute.DIRECT_RECONCILE)
                    .skipSendToOriginalEndpoint()
                    .to(reconcileMock);
        });

        AtomicLong idSeq = new AtomicLong(10L);
        reconcileMock.whenAnyExchangeReceived(exchange -> {
            AssetSnapshot snap = exchange.getIn().getBody(AssetSnapshot.class);
            Machine machine = new Machine(snap.normalizedHostname(), snap.normalizedHostname(),
                    InactivityBand.ACTIVE, Instant.parse("2026-12-18T10:00:00Z"));
            ReflectionTestUtils.setField(machine, "id", idSeq.getAndIncrement());
            SourceRecord rec = new SourceRecord(machine, SourceType.MESHCENTRAL, "ONLINE",
                    Instant.parse("2026-12-18T10:00:00Z"), "{}", Instant.parse("2026-12-18T10:00:00Z"));
            exchange.getIn().setBody(new ReconciliationResult(machine, rec, true, true));
        });

        reconcileMock.expectedMessageCount(2);

        producerTemplate.sendBody(MeshCentralConnectorRoute.DIRECT_SYNC_MESHCENTRAL, null);

        reconcileMock.assertIsSatisfied();
        verify(reconciliationService).pruneStaleSourceRecords(
                eq(SourceType.MESHCENTRAL), argThat(ids -> ids.containsAll(Set.of(10L, 11L))));
        List<Exchange> received = reconcileMock.getReceivedExchanges();
        AssetSnapshot first = received.get(0).getIn().getBody(AssetSnapshot.class);
        AssetSnapshot second = received.get(1).getIn().getBody(AssetSnapshot.class);

        assertThat(first.sourceType()).isEqualTo(SourceType.MESHCENTRAL);
        assertThat(first.normalizedHostname()).isEqualTo("PC-FIN-01");
        assertThat(first.sourceStatus()).isEqualTo("ONLINE");

        assertThat(second.sourceType()).isEqualTo(SourceType.MESHCENTRAL);
        assertThat(second.normalizedHostname()).isEqualTo("PC-HR-02");
        assertThat(second.sourceStatus()).isEqualTo("OFFLINE");
    }

    @Test
    void shouldRouteConnectionFailureToDeadLetterChannel() throws Exception {
        AdviceWith.adviceWith(camelContext, MeshCentralConnectorRoute.ROUTE_ID_MESHCENTRAL_SYNC, a -> {
            a.interceptSendToEndpoint(MeshCentralConnectorRoute.DIRECT_MESHCENTRAL_WS_FETCH)
                    .skipSendToOriginalEndpoint()
                    .throwException(new RuntimeException("WebSocket handshake failed"));
            a.interceptSendToEndpoint(SyncOrchestratorRoute.DIRECT_RECONCILE)
                    .skipSendToOriginalEndpoint()
                    .to(reconcileMock);
        });
        AdviceWith.adviceWith(camelContext, SyncOrchestratorRoute.ROUTE_ID_DLQ, a ->
                a.weaveAddFirst().to(dlqMock));

        reconcileMock.expectedMessageCount(0);
        dlqMock.expectedMessageCount(1);

        producerTemplate.sendBody(MeshCentralConnectorRoute.DIRECT_SYNC_MESHCENTRAL, null);

        reconcileMock.assertIsSatisfied();
        dlqMock.assertIsSatisfied();
        assertThat(dlqMock.getReceivedExchanges().get(0).getIn().getHeader(SyncOrchestratorRoute.HEADER_SOURCE_TYPE))
                .isEqualTo(SourceType.MESHCENTRAL);
    }

    @Test
    void shouldDelegateWsFetchSubRouteToWebSocketClient() {
        MeshCentralProperties settings = new MeshCentralProperties(
                true, "wss://mesh.example.local/control.ashx", "test-token", null, null, 2_000, 5_000);
        String expectedJson = "{\"action\":\"nodes\",\"nodes\":{}}";
        when(webSocketClient.fetchNodesPayload(settings)).thenReturn(expectedJson);

        Exchange response = producerTemplate.request(MeshCentralConnectorRoute.DIRECT_MESHCENTRAL_WS_FETCH, exchange ->
                exchange.setProperty(MeshCentralConnectorRoute.PROP_RUNTIME_SETTINGS, settings));

        assertThat(response.getIn().getBody(String.class)).isEqualTo(expectedJson);
        verify(webSocketClient).fetchNodesPayload(settings);
    }
}
