package com.parkpulse.integration.custom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.CustomConnectorAuthType;
import com.parkpulse.domain.CustomConnectorCategory;
import com.parkpulse.domain.CustomConnectorConfig;
import com.parkpulse.domain.CustomConnectorProtocol;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SyncRun;
import com.parkpulse.integration.custom.mapping.FlexibleTimestampParser;
import com.parkpulse.integration.custom.mapping.JsonPathExtractor;
import com.parkpulse.integration.custom.mapping.UniversalAssetSnapshotMapper;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.integration.orchestration.SyncOrchestratorRoute;
import com.parkpulse.repository.CustomConnectorConfigRepository;
import com.parkpulse.security.SecretCipherService;
import com.parkpulse.service.CustomConnectorFormMapper;
import com.parkpulse.service.ReconciliationPolicy;
import com.parkpulse.service.ReconciliationResult;
import com.parkpulse.service.ReconciliationService;
import com.parkpulse.service.SyncRunService;
import com.parkpulse.web.CustomConnectorForm;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.apache.camel.CamelContext;
import org.apache.camel.ProducerTemplate;
import org.apache.camel.impl.DefaultCamelContext;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class CustomConnectorFlowCoverageTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void formMapperShouldRoundTripAllProtocolsAndKeyValueHelpers() {
        CustomConnectorFormMapper mapper = new CustomConnectorFormMapper(objectMapper);
        Instant now = Instant.parse("2026-12-29T10:00:00Z");

        for (CustomConnectorProtocol proto : CustomConnectorProtocol.values()) {
            CustomConnectorForm form = new CustomConnectorForm();
            form.setSourceKey("SRC_" + proto.name());
            form.setDisplayName("Source " + proto.name());
            form.setCategory(CustomConnectorCategory.MONITORING);
            form.setProtocol(proto);
            form.setAuthType(CustomConnectorAuthType.API_KEY);
            form.setRestBaseUrl("https://api.example.com");
            form.setRestQueryParamsText("a=1\nb:2\ninvalid");
            form.setRestHeadersText("X-A=v1");
            form.setMapStatusMappingText("true=ACTIVE");
            form.setLdapUrl("ldaps://ipa.example.com:636");
            form.setSqlDbEngine("MYSQL");
            form.setSqlQuery("SELECT hostname FROM t");
            form.setWsUrl("wss://ws.example.com");

            CustomConnectorConfig entity = new CustomConnectorConfig(form.getSourceKey(), now);
            entity.updateSettings(form.getDisplayName(), form.getCategory(), "desc", true, proto,
                    form.getAuthType(), "https://ex/{externalId}", 3000, 9000, true,
                    mapper.serializeProtocolConfig(form),
                    mapper.serializeAuthConfig(form),
                    mapper.serializeMappingConfig(form),
                    null, true, false, true, false, true, false, now);

            CustomConnectorForm roundTripped = mapper.toForm(entity);
            assertThat(roundTripped.getProtocol()).isEqualTo(proto);
            assertThat(roundTripped.getDisplayName()).isEqualTo(form.getDisplayName());
            assertThat(mapper.toDefinition(roundTripped, Map.of("password", "p")).sourceKey())
                    .isEqualTo(form.getSourceKey());
        }
    }

    @Test
    void executionServiceAndCamelRouteShouldRunCustomConnectorEndToEnd() throws Exception {
        CustomConnectorConfigRepository repo = mock(CustomConnectorConfigRepository.class);
        CustomConnectorAdapter adapter = mock(CustomConnectorAdapter.class);
        ReconciliationService reconciliationService = mock(ReconciliationService.class);
        SyncRunService syncRunService = mock(SyncRunService.class);
        SecretCipherService cipher = new SecretCipherService("test-key-for-flow-coverage-12345");
        UniversalAssetSnapshotMapper snapshotMapper = new UniversalAssetSnapshotMapper(objectMapper);

        Instant now = Instant.parse("2026-12-29T10:00:00Z");
        CustomConnectorConfig cfg = new CustomConnectorConfig("EDR_TEST", now);
        cfg.updateSettings("EDR Test", CustomConnectorCategory.EDR_ANTIVIRUS, null, true,
                CustomConnectorProtocol.REST, CustomConnectorAuthType.BEARER_TOKEN, null,
                5000, 15000, false, "{}", "{}",
                "{\"itemsPath\":\"$\",\"hostnameField\":\"hostname\"}",
                cipher.encrypt("{\"token\":\"abc\"}"),
                false, true, true, true, true, true, now);

        when(repo.findByEnabledTrueOrderByDisplayNameAsc()).thenReturn(List.of(cfg));
        when(repo.findBySourceKey("EDR_TEST")).thenReturn(Optional.of(cfg));
        when(adapter.protocol()).thenReturn(CustomConnectorProtocol.REST);
        when(adapter.fetchRecords(any(), any(Integer.class)))
                .thenReturn(List.of(new RawAssetRecord(Map.of("hostname", "PC-FLOW-01"), "{\"hostname\":\"PC-FLOW-01\"}")));

        Machine machine = new Machine("PC-FLOW-01", "PC-FLOW-01", InactivityBand.ACTIVE, now);
        ReflectionTestUtils.setField(machine, "id", 55L);
        SourceRecord rec = new SourceRecord(machine, "EDR_TEST", "ACTIVE", now, "{}", now);
        when(reconciliationService.reconcileWithPolicy(any(AssetSnapshot.class), any(ReconciliationPolicy.class)))
                .thenReturn(new ReconciliationResult(machine, rec, true, true));

        SyncRun run = new SyncRun("EDR_TEST", now);
        ReflectionTestUtils.setField(run, "id", 77L);
        when(syncRunService.resolveOrStartRunId(any(String.class), any())).thenReturn(77L);

        CustomConnectorExecutionService execService = new CustomConnectorExecutionService(
                repo, new CustomConnectorAdapterRegistry(List.of(adapter)), snapshotMapper, cipher, objectMapper);
        CustomConnectorSyncRoute route = new CustomConnectorSyncRoute(
                repo, execService, reconciliationService, syncRunService);

        try (CamelContext ctx = new DefaultCamelContext()) {
            ctx.addRoutes(route);
            ctx.start();
            ProducerTemplate template = ctx.createProducerTemplate();
            template.sendBody(CustomConnectorSyncRoute.DIRECT_SYNC_CUSTOM_ALL, null);
            template.sendBodyAndHeader(CustomConnectorSyncRoute.DIRECT_SYNC_CUSTOM, "",
                    SyncOrchestratorRoute.HEADER_SOURCE_TYPE, "");
        }

        verify(reconciliationService).pruneStaleSourceRecords(any(String.class), any());
        verify(syncRunService).finishRun(77L, 1, 0, null);
        assertThat(execService.decryptSecrets(null)).isEmpty();
        assertThatThrownBy(() -> execService.executeBySourceKey("MISSING"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void jsonPathAndTimestampEdgeCases() throws Exception {
        JsonNode root = objectMapper.readTree("{\"arr\":[\"first\"],\"obj\":{\"a\":1},\"single\":{\"b\":2}}");
        assertThat(JsonPathExtractor.extractNode(null, "$.a")).isNull();
        assertThat(JsonPathExtractor.extractNode(root, "$")).isSameAs(root);
        assertThat(JsonPathExtractor.extractNode(root, "")).isSameAs(root);
        assertThat(JsonPathExtractor.extractText(root, "$.arr")).isEqualTo("first");
        assertThat(JsonPathExtractor.extractText(root, "$.obj")).contains("\"a\":1");
        assertThat(JsonPathExtractor.extractArray(root, "$.single")).hasSize(1);
        assertThat(JsonPathExtractor.extractArray(root, "$.missing")).isEmpty();

        assertThat(FlexibleTimestampParser.parse("2026-12-29T10:00:00+02:00", "ISO_8601", "", "UTC")).isNotNull();
        assertThat(FlexibleTimestampParser.parse("2026-12-29T10:00:00", "ISO_8601", "", "America/Sao_Paulo")).isNotNull();
        assertThat(FlexibleTimestampParser.parse("2026-12-29", "ISO_8601", "", "INVALID_TZ")).isNotNull();
        assertThat(FlexibleTimestampParser.parse("2026-12-29", "CUSTOM", "yyyy-MM-dd", "UTC")).isNotNull();
        assertThat(FlexibleTimestampParser.parse("2026-12-29T10:00:00Z", "CUSTOM", "", "UTC")).isNotNull();
        assertThat(FlexibleTimestampParser.parse("134100000000000000", "FILETIME", "", "UTC")).isNotNull();
    }
}
