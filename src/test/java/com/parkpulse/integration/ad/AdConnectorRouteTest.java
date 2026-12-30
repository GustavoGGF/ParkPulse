package com.parkpulse.integration.ad;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.service.AdConnectorConfigService;
import com.parkpulse.service.ReconciliationService;
import java.util.List;
import java.util.Optional;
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
@SpringBootTest
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class AdConnectorRouteTest {

    @Autowired
    private ProducerTemplate producerTemplate;

    @Autowired
    private ModelCamelContext camelContext;

    @Autowired
    private AdConnectorRoute adConnectorRoute;

    @MockitoBean
    private AdConnectorConfigService configService;

    @MockitoBean
    private AdLdapClient ldapClient;

    @MockitoBean
    private ReconciliationService reconciliationService;

    @EndpointInject("mock:reconcile")
    private MockEndpoint mockReconcile;

    @EndpointInject("mock:dlq")
    private MockEndpoint mockDlq;

    @BeforeEach
    void setUpRoutes() throws Exception {
        AdviceWith.adviceWith(camelContext, SyncOrchestratorRoute.ROUTE_ID_RECONCILE,
                a -> a.replaceFromWith("direct:reconcile-disabled-for-test"));
        AdviceWith.adviceWith(camelContext, AdConnectorRoute.ROUTE_ID_AD_SYNC,
                a -> a.weaveByToUri(SyncOrchestratorRoute.DIRECT_RECONCILE).replace().to("mock:reconcile"));
        AdviceWith.adviceWith(camelContext, SyncOrchestratorRoute.ROUTE_ID_DLQ,
                a -> a.weaveAddLast().to("mock:dlq"));
    }

    @Test
    void shouldFetchAndPublishSnapshotsToReconcile() throws Exception {
        AdConnectionSettings settings = new AdConnectionSettings(
                "ldap://dc01.corp.local:389",
                "OU=Computers,DC=corp,DC=local",
                "CN=svc,DC=corp,DC=local",
                "secret",
                "(objectClass=computer)",
                5000,
                15000,
                500);
        when(configService.isEnabled()).thenReturn(true);
        when(configService.resolveRuntimeSettings()).thenReturn(Optional.of(settings));
        when(ldapClient.fetchComputers(settings)).thenReturn(List.of(
                new AdComputerEntry("CN=PC-01,DC=corp,DC=local", "pc-01", "pc-01.corp.local",
                        "Windows 11", "4096", "134129520000000000"),
                new AdComputerEntry("CN=PC-02,DC=corp,DC=local", "pc-02", "pc-02.corp.local",
                        "Windows 10", "4098", "0")));

        assertThat(adConnectorRoute.sourceType()).isEqualTo(SourceType.AD);
        assertThat(adConnectorRoute.endpointUri()).isEqualTo(AdConnectorRoute.DIRECT_SYNC_AD);
        assertThat(adConnectorRoute.enabled()).isTrue();

        mockReconcile.expectedMessageCount(2);

        producerTemplate.sendBody(AdConnectorRoute.DIRECT_SYNC_AD, null);

        mockReconcile.assertIsSatisfied();
        AssetSnapshot first = mockReconcile.getExchanges().get(0).getIn().getBody(AssetSnapshot.class);
        AssetSnapshot second = mockReconcile.getExchanges().get(1).getIn().getBody(AssetSnapshot.class);
        assertThat(first.normalizedHostname()).isEqualTo("PC-01");
        assertThat(first.sourceStatus()).isEqualTo("ACTIVE");
        assertThat(second.normalizedHostname()).isEqualTo("PC-02");
        assertThat(second.sourceStatus()).isEqualTo("DISABLED");
    }

    @Test
    void shouldDoNothingWhenConnectorIsDisabled() throws Exception {
        when(configService.resolveRuntimeSettings()).thenReturn(Optional.empty());
        mockReconcile.expectedMessageCount(0);

        producerTemplate.sendBody(AdConnectorRoute.DIRECT_SYNC_AD, null);

        mockReconcile.assertIsSatisfied();
        verifyNoInteractions(ldapClient);
    }

    @Test
    void shouldRouteFailuresToDeadLetterChannel() throws Exception {
        AdConnectionSettings settings = new AdConnectionSettings(
                "ldap://dc01.corp.local:389",
                "OU=Computers,DC=corp,DC=local",
                "CN=svc,DC=corp,DC=local",
                "secret",
                "(objectClass=computer)",
                5000,
                15000,
                500);
        when(configService.resolveRuntimeSettings()).thenReturn(Optional.of(settings));
        when(ldapClient.fetchComputers(settings)).thenThrow(new IllegalStateException("LDAP unreachable"));

        mockDlq.expectedMessageCount(1);

        producerTemplate.sendBody(AdConnectorRoute.DIRECT_SYNC_AD, null);

        mockDlq.assertIsSatisfied();
    }

    @Test
    void shouldRejectInvalidLdapSettingsBeforeInvokingClient() throws Exception {
        AdConnectionSettings injected = new AdConnectionSettings(
                "ldap://dc01.corp.local:389",
                "OU=Computers,DC=corp,DC=local",
                "CN=svc,DC=corp,DC=local",
                "secret",
                "(objectClass=computer))(cn=*",
                5000,
                15000,
                500);
        when(configService.resolveRuntimeSettings()).thenReturn(Optional.of(injected));
        mockDlq.expectedMessageCount(1);

        producerTemplate.sendBody(AdConnectorRoute.DIRECT_SYNC_AD, null);

        mockDlq.assertIsSatisfied();
        verifyNoInteractions(ldapClient);
    }
}
