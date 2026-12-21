package com.parkpulse.integration.glpi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.service.ReconciliationResult;
import com.parkpulse.service.ReconciliationService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.test.util.ReflectionTestUtils;
import org.apache.camel.EndpointInject;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.builder.AdviceWith;
import org.apache.camel.component.mock.MockEndpoint;
import org.apache.camel.model.ModelCamelContext;
import org.apache.camel.test.spring.junit5.CamelSpringBootTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@CamelSpringBootTest
@SpringBootTest(properties = {
        "parkpulse.connectors.glpi.enabled=true",
        "parkpulse.connectors.glpi.base-url=http://glpi.test/apirest.php",
        "parkpulse.connectors.glpi.app-token=test-app-token",
        "parkpulse.connectors.glpi.user-token=test-user-token",
        "parkpulse.connectors.glpi.page-size=2"
})
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class GlpiConnectorRouteTest {

    @Autowired
    private ProducerTemplate producerTemplate;

    @Autowired
    private ModelCamelContext camelContext;

    @Autowired
    private GlpiConnectorRoute glpiConnectorRoute;

    @MockitoBean
    private ReconciliationService reconciliationService;

    @EndpointInject("mock:reconcile")
    private MockEndpoint mockReconcile;

    @EndpointInject("mock:dlq")
    private MockEndpoint mockDlq;

    @EndpointInject("mock:glpi-kill")
    private MockEndpoint mockKillSession;

    @BeforeEach
    void setUpRoutes() throws Exception {
        AdviceWith.adviceWith(camelContext, SyncOrchestratorRoute.ROUTE_ID_RECONCILE,
                a -> a.replaceFromWith("direct:reconcile-disabled-for-test"));
        AdviceWith.adviceWith(camelContext, GlpiConnectorRoute.ROUTE_ID_GLPI_PAGINATE,
                a -> a.weaveByToUri(SyncOrchestratorRoute.DIRECT_RECONCILE).replace().to("mock:reconcile"));
        AdviceWith.adviceWith(camelContext, SyncOrchestratorRoute.ROUTE_ID_DLQ,
                a -> a.weaveAddLast().to("mock:dlq"));
        AdviceWith.adviceWith(camelContext, GlpiConnectorRoute.ROUTE_ID_GLPI_KILL, a -> {
            a.weaveByToUri("${exchangeProperty.glpiKillUrl}").replace().to("mock:glpi-kill");
        });
    }

    @Test
    void shouldAuthenticatePaginatePublishSnapshotsAndKillSession() throws Exception {
        List<String> observedRanges = new ArrayList<>();
        AtomicLong idSeq = new AtomicLong(1L);
        mockReconcile.whenAnyExchangeReceived(exchange -> {
            AssetSnapshot snap = exchange.getIn().getBody(AssetSnapshot.class);
            Machine machine = new Machine(snap.normalizedHostname(), snap.normalizedHostname(),
                    InactivityBand.ACTIVE, Instant.parse("2026-12-18T10:00:00Z"));
            ReflectionTestUtils.setField(machine, "id", idSeq.getAndIncrement());
            SourceRecord rec = new SourceRecord(machine, SourceType.GLPI, "ACTIVE",
                    Instant.parse("2026-12-18T10:00:00Z"), "{}", Instant.parse("2026-12-18T10:00:00Z"));
            exchange.getIn().setBody(new ReconciliationResult(machine, rec, true, true));
        });
        AdviceWith.adviceWith(camelContext, GlpiConnectorRoute.ROUTE_ID_GLPI_INIT,
                a -> a.weaveByToUri("${exchangeProperty.glpiInitUrl}").replace().setBody(a.constant("{\"session_token\":\"sess-123\"}")));
        AdviceWith.adviceWith(camelContext, GlpiConnectorRoute.ROUTE_ID_GLPI_FETCH,
                a -> a.weaveByToUri("${exchangeProperty.glpiFetchUrl}").replace().process(exchange -> {
                    String range = exchange.getProperty(GlpiConnectorRoute.PROP_RANGE, String.class);
                    observedRanges.add(range);
                    if ("0-1".equals(range)) {
                        exchange.getIn().setBody("""
                                [
                                  {"id":1,"name":"pc-01","serial":"SN1","is_deleted":0,"last_inventory_update":"2026-12-18 10:00:00"},
                                  {"id":2,"name":"pc-02","serial":"SN2","is_deleted":0,"last_inventory_update":"2026-12-18 10:05:00"}
                                ]
                                """);
                    } else {
                        exchange.getIn().setBody("""
                                [
                                  {"id":3,"name":"pc-03","serial":"SN3","is_deleted":1,"date_mod":"2026-12-17 09:00:00"}
                                ]
                                """);
                    }
                }));

        assertThat(glpiConnectorRoute.sourceType()).isEqualTo(SourceType.GLPI);
        assertThat(glpiConnectorRoute.endpointUri()).isEqualTo(GlpiConnectorRoute.DIRECT_SYNC_GLPI);
        assertThat(glpiConnectorRoute.enabled()).isTrue();

        mockReconcile.expectedMessageCount(3);
        mockKillSession.expectedMessageCount(1);

        producerTemplate.sendBody(GlpiConnectorRoute.DIRECT_SYNC_GLPI, null);

        mockReconcile.assertIsSatisfied();
        mockKillSession.assertIsSatisfied();
        assertThat(observedRanges).containsExactly("0-1", "2-3");
        verify(reconciliationService).pruneStaleSourceRecords(
                eq(SourceType.GLPI), argThat(ids -> ids.containsAll(Set.of(1L, 2L, 3L))));

        AssetSnapshot third = mockReconcile.getExchanges().get(2).getIn().getBody(AssetSnapshot.class);
        assertThat(third.normalizedHostname()).isEqualTo("PC-03");
        assertThat(third.sourceStatus()).isEqualTo("DELETED");
    }

    @Test
    void shouldKillSessionAndRouteToDlqWhenPageFetchFails() throws Exception {
        AdviceWith.adviceWith(camelContext, GlpiConnectorRoute.ROUTE_ID_GLPI_INIT,
                a -> a.weaveByToUri("${exchangeProperty.glpiInitUrl}").replace().setBody(a.constant("{\"session_token\":\"sess-err\"}")));
        AdviceWith.adviceWith(camelContext, GlpiConnectorRoute.ROUTE_ID_GLPI_FETCH,
                a -> a.weaveByToUri("${exchangeProperty.glpiFetchUrl}").replace().process(exchange -> {
                    throw new IllegalStateException("GLPI HTTP 500");
                }));

        mockKillSession.expectedMessageCount(1);
        mockDlq.expectedMessageCount(1);

        producerTemplate.sendBody(GlpiConnectorRoute.DIRECT_SYNC_GLPI, null);

        mockKillSession.assertIsSatisfied();
        mockDlq.assertIsSatisfied();
    }

    @Test
    void shouldNotKillSessionWhenInitSessionFails() throws Exception {
        AdviceWith.adviceWith(camelContext, GlpiConnectorRoute.ROUTE_ID_GLPI_INIT,
                a -> a.weaveByToUri("${exchangeProperty.glpiInitUrl}").replace().process(exchange -> {
                    throw new IllegalStateException("GLPI auth failed");
                }));

        mockKillSession.expectedMessageCount(0);
        mockDlq.expectedMessageCount(1);

        producerTemplate.sendBody(GlpiConnectorRoute.DIRECT_SYNC_GLPI, null);

        mockKillSession.assertIsSatisfied();
        mockDlq.assertIsSatisfied();
    }
}