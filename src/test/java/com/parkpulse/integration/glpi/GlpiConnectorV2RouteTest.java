package com.parkpulse.integration.glpi;

import static org.assertj.core.api.Assertions.assertThat;

import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.service.ReconciliationService;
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
        "parkpulse.connectors.glpi.api-version=V2",
        "parkpulse.connectors.glpi.base-url=https://suporte.test/api.php/v2.3",
        "parkpulse.connectors.glpi.oauth-client-id=client-123",
        "parkpulse.connectors.glpi.oauth-client-secret=secret-456",
        "parkpulse.connectors.glpi.oauth-username=svc_parkpulse",
        "parkpulse.connectors.glpi.oauth-password=svc_pass",
        "parkpulse.connectors.glpi.page-size=2"
})
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class GlpiConnectorV2RouteTest {

    @Autowired
    private ProducerTemplate producerTemplate;

    @Autowired
    private ModelCamelContext camelContext;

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
        AdviceWith.adviceWith(camelContext, GlpiConnectorRoute.ROUTE_ID_GLPI_V2_PAGINATE,
                a -> a.weaveByToUri(SyncOrchestratorRoute.DIRECT_RECONCILE).replace().to("mock:reconcile"));
        AdviceWith.adviceWith(camelContext, SyncOrchestratorRoute.ROUTE_ID_DLQ,
                a -> a.weaveAddLast().to("mock:dlq"));
        AdviceWith.adviceWith(camelContext, GlpiConnectorRoute.ROUTE_ID_GLPI_KILL,
                a -> a.weaveByToUri("${exchangeProperty.glpiKillUrl}").replace().to("mock:glpi-kill"));
    }

    @Test
    void shouldAuthenticateOAuth2PaginateAndPublishSnapshots() throws Exception {
        AdviceWith.adviceWith(camelContext, GlpiConnectorRoute.ROUTE_ID_GLPI_V2_TOKEN,
                a -> a.weaveByToUri("${exchangeProperty.glpiV2TokenUrl}")
                        .replace().setBody(a.constant("{\"access_token\":\"oauth-tok-999\"}")));
        AdviceWith.adviceWith(camelContext, GlpiConnectorRoute.ROUTE_ID_GLPI_V2_FETCH,
                a -> a.weaveByToUri("${exchangeProperty.glpiV2FetchUrl}").replace().process(exchange -> {
                    int offset = exchange.getProperty(GlpiConnectorRoute.PROP_OFFSET, Integer.class);
                    assertThat(exchange.getIn().getHeader("Authorization", String.class))
                            .isEqualTo("Bearer oauth-tok-999");
                    if (offset == 0) {
                        exchange.getIn().setBody("""
                                {"data":[
                                  {"id":1,"name":"pc-v2-01","serial":"SNV2-1","is_deleted":0,"last_inventory_update":"2026-12-18 11:00:00"},
                                  {"id":2,"name":"pc-v2-02","serial":"SNV2-2","is_deleted":0,"last_inventory_update":"2026-12-18 11:05:00"}
                                ]}
                                """);
                    } else {
                        exchange.getIn().setBody("""
                                {"data":[
                                  {"id":3,"name":"pc-v2-03","serial":"SNV2-3","is_deleted":1,"date_mod":"2026-12-17 09:00:00"}
                                ]}
                                """);
                    }
                }));

        mockReconcile.expectedMessageCount(3);
        mockKillSession.expectedMessageCount(0);

        producerTemplate.sendBody(GlpiConnectorRoute.DIRECT_SYNC_GLPI, null);

        mockReconcile.assertIsSatisfied();
        mockKillSession.assertIsSatisfied();
        AssetSnapshot first = mockReconcile.getExchanges().get(0).getIn().getBody(AssetSnapshot.class);
        assertThat(first.normalizedHostname()).isEqualTo("PC-V2-01");
    }

    @Test
    void shouldRouteToDlqWhenOAuthTokenFails() throws Exception {
        AdviceWith.adviceWith(camelContext, GlpiConnectorRoute.ROUTE_ID_GLPI_V2_TOKEN,
                a -> a.weaveByToUri("${exchangeProperty.glpiV2TokenUrl}").replace().process(exchange -> {
                    throw new IllegalStateException("OAuth2 401");
                }));

        mockDlq.expectedMessageCount(1);
        mockKillSession.expectedMessageCount(0);

        producerTemplate.sendBody(GlpiConnectorRoute.DIRECT_SYNC_GLPI, null);

        mockDlq.assertIsSatisfied();
        mockKillSession.assertIsSatisfied();
    }
}