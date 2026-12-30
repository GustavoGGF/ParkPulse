package com.parkpulse.integration.custom;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import tools.jackson.databind.ObjectMapper;
import com.parkpulse.config.DivergenceProperties;
import com.parkpulse.config.InactivityProperties;
import com.parkpulse.domain.CustomConnectorAuthType;
import com.parkpulse.domain.CustomConnectorCategory;
import com.parkpulse.domain.CustomConnectorConfig;
import com.parkpulse.domain.CustomConnectorProtocol;
import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.custom.adapter.LdapCustomConnectorAdapter;
import com.parkpulse.integration.custom.adapter.RestAuthResolver;
import com.parkpulse.integration.custom.adapter.RestCustomConnectorAdapter;
import com.parkpulse.integration.custom.mapping.JsonPathExtractor;
import com.parkpulse.integration.custom.mapping.UniversalAssetSnapshotMapper;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.repository.CustomConnectorConfigRepository;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.repository.SourceRecordRepository;
import com.parkpulse.service.DivergenceDetectionService;
import com.parkpulse.service.DnsPayloadIpExtractor;
import com.parkpulse.service.InactivityClassificationService;
import com.parkpulse.service.MachineDivergence;
import com.parkpulse.service.MachineMatcher;
import com.parkpulse.service.ReconciliationPolicy;
import com.parkpulse.service.ReconciliationResult;
import com.parkpulse.service.ReconciliationService;
import com.sun.net.httpserver.HttpServer;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.naming.directory.BasicAttributes;
import javax.naming.ldap.Control;
import javax.naming.ldap.PagedResultsResponseControl;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class FinalBranchCoverageTest {

    private static final Instant NOW = Instant.parse("2026-12-29T10:00:00Z");
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void reconciliationAndDivergenceShouldCoverCustomPolicyBranches() {
        MachineRepository machineRepo = mock(MachineRepository.class);
        SourceRecordRepository recRepo = mock(SourceRecordRepository.class);
        CustomConnectorConfigRepository customRepo = mock(CustomConnectorConfigRepository.class);
        MachineMatcher matcher = mock(MachineMatcher.class);
        InactivityClassificationService inactivity = new InactivityClassificationService(new InactivityProperties(30, 60, 90), clock);

        ReconciliationService recService = new ReconciliationService(machineRepo, recRepo, matcher, inactivity, clock, customRepo);

        AssetSnapshot customSnap = AssetSnapshot.of("CUSTOM_ONLY", "PC-NEW", null, null, null, null, "ACTIVE", NOW, "{}");
        when(matcher.findMatch(customSnap)).thenReturn(Optional.empty());
        ReconciliationResult skipped = recService.reconcileWithPolicy(customSnap, new ReconciliationPolicy(false, false));
        assertThat(skipped.machine()).isNull();
        assertThat(skipped.machineCreated()).isFalse();

        Machine m1 = new Machine("PC-1", "PC-1", InactivityBand.ACTIVE, NOW);
        ReflectionTestUtils.setField(m1, "id", 1L);
        Machine m2 = new Machine("PC-2", "PC-2", InactivityBand.ACTIVE, NOW);
        ReflectionTestUtils.setField(m2, "id", 2L);

        CustomConnectorConfig cfg = new CustomConnectorConfig("EDR_COV", NOW);
        cfg.updateSettings("EDR Cov", CustomConnectorCategory.EDR_ANTIVIRUS, null, true,
                CustomConnectorProtocol.REST, CustomConnectorAuthType.NONE, null,
                5000, 15000, false, "{}", "{}", "{}", null,
                true, true, true, true, false, true, NOW);

        SourceRecord adM1 = new SourceRecord(m1, SourceType.AD, "ACTIVE", NOW, "{}", NOW);
        SourceRecord customM2 = new SourceRecord(m2, "EDR_COV", "ACTIVE", NOW, "{}", NOW);

        when(machineRepo.findAll()).thenReturn(List.of(m1, m2));
        when(recRepo.findAll()).thenReturn(List.of(adM1, customM2));
        when(customRepo.findByEnabledTrueOrderByDisplayNameAsc()).thenReturn(List.of(cfg));

        DivergenceDetectionService divService = new DivergenceDetectionService(
                machineRepo, recRepo, new DnsPayloadIpExtractor(objectMapper), new DivergenceProperties(90), clock, customRepo);
        List<MachineDivergence> results = divService.detectAll();
        assertThat(results.get(0).divergences()).contains(DivergenceType.MISSING_IN_CUSTOM_CONNECTOR);
        assertThat(results.get(1).divergences()).contains(DivergenceType.IN_CUSTOM_CONNECTOR_MISSING_AD);

        when(recRepo.findBySourceKey("EDR_COV")).thenReturn(List.of(customM2));
        when(recRepo.findByMachineId(2L)).thenReturn(List.of());
        assertThat(recService.pruneStaleSourceRecords("EDR_COV", java.util.Set.of(99L))).isEqualTo(1);
    }

    @Test
    void ldapHelpersAndRestEdgeBranchesShouldBeCovered() throws Exception {
        LdapCustomConnectorAdapter ldap = new LdapCustomConnectorAdapter(objectMapper);
        Method toRaw = LdapCustomConnectorAdapter.class.getDeclaredMethod("toRawRecord", javax.naming.directory.Attributes.class, String.class);
        toRaw.setAccessible(true);
        BasicAttributes attrs = new BasicAttributes("cn", "PC-LDAP-01");
        RawAssetRecord rec = (RawAssetRecord) toRaw.invoke(ldap, attrs, "cn=PC-LDAP-01,dc=corp");
        assertThat(rec.fields().get("cn")).isEqualTo("PC-LDAP-01");

        Method extractCookie = LdapCustomConnectorAdapter.class.getDeclaredMethod("extractCookie", Control[].class);
        extractCookie.setAccessible(true);
        assertThat(extractCookie.invoke(null, new Object[]{null})).isNull();
        assertThat(extractCookie.invoke(null, new Object[]{new Control[]{new PagedResultsResponseControl("1.2.840.113556.1.4.319", false, new byte[]{0x30, 0x05, 0x02, 0x01, 0x00, 0x04, 0x00})}})).isNull();

        HttpServer server = HttpServer.create(new InetSocketAddress(0), 0);
        int[] portRef = new int[1];
        server.createContext("/cursor-q", ex -> {
            String q = ex.getRequestURI().getQuery();
            String json = (q != null && q.contains("c=p2"))
                    ? "{\"items\":[{\"h\":\"PC-2\"}]}"
                    : "{\"items\":[{\"h\":\"PC-1\"}],\"next\":\"p2\"}";
            byte[] b = json.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.createContext("/next-body", ex -> {
            String path = ex.getRequestURI().getPath();
            String json = path.endsWith("/2")
                    ? "{\"items\":[{\"h\":\"PC-B2\"}]}"
                    : "{\"items\":[{\"h\":\"PC-B1\"}],\"nextUrl\":\"http://127.0.0.1:" + portRef[0] + "/next-body/2\"}";
            byte[] b = json.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.createContext("/next-body/2", ex -> {
            byte[] b = "{\"items\":[{\"h\":\"PC-B2\"}]}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length);
            ex.getResponseBody().write(b);
            ex.close();
        });
        server.start();
        portRef[0] = server.getAddress().getPort();
        try {
            String base = "http://127.0.0.1:" + portRef[0];
            RestCustomConnectorAdapter rest = new RestCustomConnectorAdapter(objectMapper, new RestAuthResolver(objectMapper));
            FieldMappingConfig map = new FieldMappingConfig("$.items", "h", "", "", "", "", "", "", "", "ISO_8601", "", "UTC", Map.of(), "", "");

            List<RawAssetRecord> c = rest.fetchRecords(new CustomConnectorDefinition(
                    1L, "R", "R", CustomConnectorCategory.OTHER, true,
                    CustomConnectorProtocol.REST, CustomConnectorAuthType.NONE, 2000, 2000, false,
                    new RestProtocolConfig(base, "cursor-q", "GET", Map.of(), Map.of(), "",
                            "CURSOR", "", "", 1, "", "$.next", "c", false, "", 1, 5),
                    LdapProtocolConfig.empty(), SqlProtocolConfig.empty(), WebSocketProtocolConfig.empty(),
                    AuthConfig.empty(), map, Map.of(), true, ReconciliationPolicy.DEFAULT), 0);
            assertThat(c).hasSize(2);

            List<RawAssetRecord> n = rest.fetchRecords(new CustomConnectorDefinition(
                    1L, "R", "R", CustomConnectorCategory.OTHER, true,
                    CustomConnectorProtocol.REST, CustomConnectorAuthType.NONE, 2000, 2000, false,
                    new RestProtocolConfig(base, "/next-body", "GET", Map.of(), Map.of(), "",
                            "NEXT_URL", "", "", 1, "", "", "", false, "$.nextUrl", 1, 5),
                    LdapProtocolConfig.empty(), SqlProtocolConfig.empty(), WebSocketProtocolConfig.empty(),
                    AuthConfig.empty(), map, Map.of(), true, ReconciliationPolicy.DEFAULT), 0);
            assertThat(n).hasSize(2);

            // Extra JsonPath + Mapper branches
            assertThat(JsonPathExtractor.extractNode(objectMapper.readTree("{\"a\":1}"), "$a")).isNotNull();
            assertThat(JsonPathExtractor.extractText(null, "$.a")).isNull();
            assertThat(JsonPathExtractor.extractArray(null, "$.a")).isEmpty();
            UniversalAssetSnapshotMapper mapper = new UniversalAssetSnapshotMapper(objectMapper);
            assertThat(mapper.map("X", new RawAssetRecord(Map.of("HOST", "pc-3"), "{\"host\":\"pc-3\",\"externalId\":\"e1\"}"),
                    new FieldMappingConfig("$", "host", "", "", "", "", "", "", "externalId",
                            "ISO_8601", "", "UTC", Map.of(), "", ""))).isPresent();

            // Record defaults & validation branches for custom connector configs
            assertThat(new RestProtocolConfig("", "", "", null, null, "", "", "", "", -1, "", "", "", false, "", 0, 0).maxPages()).isEqualTo(50);
            assertThat(new LdapProtocolConfig("", "", "", "", 0).searchScope()).isEqualTo("SUBTREE");
            assertThat(new SqlProtocolConfig("", "", 0, "", "", "", 0, 0).maxRows()).isEqualTo(10000);
            assertThat(new AuthConfig("", "", "", "", "", "", "", "", "", null, "", "", "", "", "").apiKeyLocation()).isEqualTo("HEADER");
            assertThat(new FieldMappingConfig("", "", "", "", "", "", "", "", "", "", "", "", null, "", "").timezone()).isEqualTo("UTC");
            assertThat(new CustomConnectorDefinition(1L, "K", "D", CustomConnectorCategory.OTHER, true,
                    CustomConnectorProtocol.REST, CustomConnectorAuthType.NONE, 1000, 1000, false,
                    null, null, null, null, null, null, null, true, null).secret("missing")).isEmpty();

            // SyncSourceRegistry with enabled custom connectors
            com.parkpulse.repository.CustomConnectorConfigRepository ccRepo = mock(com.parkpulse.repository.CustomConnectorConfigRepository.class);
            CustomConnectorConfig cc = new CustomConnectorConfig("MY_EDR", NOW);
            cc.updateSettings("My EDR", CustomConnectorCategory.EDR_ANTIVIRUS, null, true,
                    CustomConnectorProtocol.REST, CustomConnectorAuthType.NONE, null,
                    5000, 15000, false, "{}", "{}", "{}", null, false, true, true, true, true, true, NOW);
            when(ccRepo.existsByEnabledTrue()).thenReturn(true);
            when(ccRepo.findByEnabledTrueOrderByDisplayNameAsc()).thenReturn(List.of(cc));
            com.parkpulse.integration.orchestration.SyncSourceRegistry reg =
                    new com.parkpulse.integration.orchestration.SyncSourceRegistry(List.of(), null, ccRepo);
            assertThat(reg.resolveActiveSourceKeys()).contains("MY_EDR");
            assertThat(reg.resolveSecondaryEndpoints()).contains(CustomConnectorSyncRoute.DIRECT_SYNC_CUSTOM_ALL);
            assertThat(reg.resolveSourceType("")).isEmpty();
            assertThat(reg.resolveSourceType("direct:missing")).isEmpty();

            // Extra RestAuthResolver edge branches
            RestAuthResolver resolver = new RestAuthResolver(objectMapper);
            java.net.http.HttpClient http = java.net.http.HttpClient.newHttpClient();
            assertThat(resolver.resolve(new CustomConnectorDefinition(1L, "K", "D", CustomConnectorCategory.OTHER, true,
                    CustomConnectorProtocol.REST, CustomConnectorAuthType.BEARER_TOKEN, 1000, 1000, false,
                    null, null, null, null, AuthConfig.empty(), FieldMappingConfig.empty(), Map.of(), true, null), http).headers()).isEmpty();
            assertThat(resolver.resolve(new CustomConnectorDefinition(1L, "K", "D", CustomConnectorCategory.OTHER, true,
                    CustomConnectorProtocol.REST, CustomConnectorAuthType.API_KEY, 1000, 1000, false,
                    null, null, null, null, AuthConfig.empty(), FieldMappingConfig.empty(), Map.of(), true, null), http).headers()).isEmpty();
            assertThat(resolver.resolve(new CustomConnectorDefinition(1L, "K", "D", CustomConnectorCategory.OTHER, true,
                    CustomConnectorProtocol.REST, null, 1000, 1000, false,
                    null, null, null, null, AuthConfig.empty(), FieldMappingConfig.empty(), Map.of(), true, null), http).headers()).isEmpty();
            assertThat(new RestAuthResolver.ResolvedAuth(Map.of(), Map.of(), () -> {}).headers()).isEmpty();
            new RestAuthResolver.ResolvedAuth(Map.of(), Map.of(), null).close();

            // Extra JsonPath + UniversalAssetSnapshotMapper branches
            assertThat(JsonPathExtractor.extractNode(objectMapper.readTree("{\"a\":1}"), "$.")).isNotNull();
            assertThat(JsonPathExtractor.extractNode(objectMapper.readTree("{\"a\":1}"), "a..b")).isNull();
            assertThat(JsonPathExtractor.extractNode(objectMapper.readTree("{\"a\":null}"), "a.b")).isNull();
            assertThat(JsonPathExtractor.extractNode(objectMapper.readTree("{\"a\":[]}"), "a[0]")).isNull();
            assertThat(JsonPathExtractor.extractNode(objectMapper.readTree("{}"), "a[0]")).isNull();
            assertThat(JsonPathExtractor.extractText(objectMapper.readTree("{\"a\":[{}]}"), "a")).isNull();
            assertThat(mapper.map("X", new RawAssetRecord(Map.of("HOST", "  "), "{\"host\":\"pc-4\",\"st\":\"on\"}"),
                    new FieldMappingConfig("$", "HOST", "", "", "", "", "st", "", "",
                            "ISO_8601", "", "UTC", Map.of("ON", "ACTIVE"), "", ""))).isEmpty();
            assertThat(mapper.map("X", new RawAssetRecord(Map.of(), "{\"host\":\"pc-5\",\"type\":\"srv\"}"),
                    new FieldMappingConfig("$", "host", "", "", "", "", "", "", "",
                            "ISO_8601", "", "UTC", Map.of(), "type", "ws"))).isEmpty();
            assertThat(mapper.map("X", new RawAssetRecord(Map.of(), "{\"hostname\":\"pc-6\"}"), null)).isPresent();
            assertThat(mapper.map("X", new RawAssetRecord(Map.of(), ""),
                    new FieldMappingConfig("$", "host", "", "", "", "", "", "", "",
                            "ISO_8601", "", "UTC", Map.of(), "", ""))).isEmpty();
            assertThat(mapper.map("X", new RawAssetRecord(Map.of("fqdn", "pc-7.corp.local"), "{}"),
                    new FieldMappingConfig("$", "", "fqdn", "", "", "", "", "", "",
                            "ISO_8601", "", "UTC", Map.of(), "", ""))).isPresent();
            assertThat(mapper.map("X", new RawAssetRecord(Map.of("serial", "SN9"), "{}"),
                    new FieldMappingConfig("$", "", "", "serial", "", "", "", "", "",
                            "ISO_8601", "", "UTC", Map.of(), "", ""))).isPresent();
            assertThat(mapper.map("X", new RawAssetRecord(Map.of("mac", "aa:bb:cc:dd:ee:ff"), "{}"),
                    new FieldMappingConfig("$", "", "", "", "mac", "", "", "", "",
                            "ISO_8601", "", "UTC", Map.of(), "", ""))).isPresent();
            assertThat(mapper.map("X", new RawAssetRecord(Map.of("HOST", "pc-8", "ST", "raw"), "{}"),
                    new FieldMappingConfig("$", "host", "", "", "", "", "st", "", "",
                            "ISO_8601", "", "UTC", Map.of("RAW", "  "), "", ""))).isPresent();
            assertThat(mapper.map("X", new RawAssetRecord(Map.of("HOST", "pc-9"), "{\"host\":\"pc-9\",\"ext\":\"1\"}"),
                    new FieldMappingConfig("$", "host", "", "", "", "", "", "", "ext",
                            "ISO_8601", "", "UTC", Map.of(), "", ""))).isPresent();

            // Extra CustomConnectorAdapterRegistry branch
            assertThat(new CustomConnectorAdapterRegistry(null)).isNotNull();
            org.assertj.core.api.Assertions.assertThatThrownBy(
                    () -> new CustomConnectorAdapterRegistry(List.of()).getAdapter(CustomConnectorProtocol.SQL))
                    .isInstanceOf(IllegalArgumentException.class);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void domainOverloadsAndNullEdgeCases() {
        assertThat(SourceType.fromKeyOrNull(null)).isNull();
        assertThat(SourceType.fromKeyOrNull("  ")).isNull();
        assertThat(SourceType.fromKeyOrNull("ad")).isEqualTo(SourceType.AD);
        assertThat(SourceType.fromKeyOrNull("CUSTOM_XYZ")).isNull();
        assertThat(SourceType.isReservedKey("GLPI")).isTrue();
        assertThat(SourceType.isReservedKey("CUSTOM_XYZ")).isFalse();

        assertThat(new com.parkpulse.service.DivergenceFilter(null, null, SourceType.AD).sourceKey()).isEqualTo("AD");
        assertThat(new com.parkpulse.service.DivergenceFilter(null, null, null, "  ", null).sourceKey()).isNull();
        assertThat(new com.parkpulse.service.DivergenceFilter(null, null, null, "ad", null).sourceType()).isEqualTo(SourceType.AD);
        assertThat(new com.parkpulse.service.DivergenceFilter(null, null, null, "custom_1", null).sourceType()).isNull();

        Machine m = new Machine("PC-D", "PC-D", InactivityBand.ACTIVE, NOW);
        MachineDivergence md = new MachineDivergence(m, null, null);
        assertThat(md.presentSources()).isEmpty();
        assertThat(md.presentSourceKeys()).isEmpty();
        assertThat(md.customDivergences()).isEmpty();

        com.parkpulse.service.MachineDetail detail = new com.parkpulse.service.MachineDetail(m, null, null, null, null, null, null, null);
        assertThat(detail.customRecords()).isEmpty();
        assertThat(detail.customDivergences()).isEmpty();

        com.parkpulse.service.SyncRunSummary s1 = new com.parkpulse.service.SyncRunSummary(SourceType.AD, null, null, null, 0, 0, null);
        assertThat(s1.sourceLabel()).isEqualTo("AD");
        assertThat(s1.formattedStartedAt()).isEqualTo("-");
        assertThat(s1.formattedFinishedAt()).isEqualTo("Em andamento");
        com.parkpulse.service.SyncRunSummary s2 = new com.parkpulse.service.SyncRunSummary("", null, null, null, NOW, 0, 0, null);
        assertThat(s2.sourceLabel()).isEqualTo("Todas as fontes");
        assertThat(s2.formattedFinishedAt()).isNotEqualTo("Em andamento");

        com.parkpulse.service.CustomConnectorTestResult fail = com.parkpulse.service.CustomConnectorTestResult.failure("err", 10L);
        assertThat(fail.success()).isFalse();
        assertThat(fail.sampleSnapshots()).isEmpty();
        assertThat(new com.parkpulse.service.CustomConnectorTestResult(true, "ok", 5L, 0, null, null).sampleSnapshots()).isEmpty();

        assertThat(new RawAssetRecord(null, null).rawJson()).isEqualTo("{}");
        assertThat(new CustomConnectorConfig("K", NOW).getCategory()).isEqualTo(CustomConnectorCategory.OTHER);
        CustomConnectorConfig cfg = new CustomConnectorConfig("K", NOW);
        cfg.updateSettings("Name", null, null, false, CustomConnectorProtocol.REST, null, null, 1000, 1000, false, "", "", "", null, false, false, false, false, false, false, NOW);
        assertThat(cfg.getAuthType()).isEqualTo(CustomConnectorAuthType.NONE);
        assertThat(cfg.getProtocolConfig()).isEqualTo("{}");
        assertThat(cfg.getAuthConfig()).isEqualTo("{}");
        assertThat(cfg.getMappingConfig()).isEqualTo("{}");

        assertThat(CustomConnectorProtocol.REST.getLabel()).isNotBlank();
        assertThat(CustomConnectorCategory.EDR_ANTIVIRUS.getLabel()).isNotBlank();
        assertThat(CustomConnectorAuthType.SESSION_LOGIN.getLabel()).isNotBlank();

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new SourceRecord(m, "  ", "ACTIVE", NOW, "{}", NOW))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new SourceRecord(m, (String) null, "ACTIVE", NOW, "{}", NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new com.parkpulse.domain.SyncRun("  ", NOW).getSourceKey()).isNull();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new AssetSnapshot("  ", "h", "H", null, null, null, null, null, null, "{}"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(AssetSnapshot.of("CUSTOM", null, "pc.corp.local", null, null, null, null, null, null).normalizedHostname())
                .isEqualTo("PC");
        assertThat(com.parkpulse.integration.custom.adapter.TrustAllLdapSocketFactory.getDefault()).isNotNull();

        LdapCustomConnectorAdapter ldap = new LdapCustomConnectorAdapter(objectMapper);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> ldap.fetchRecords(new CustomConnectorDefinition(
                1L, "LDAPS", "LDAPS", CustomConnectorCategory.OTHER, true,
                CustomConnectorProtocol.LDAP, CustomConnectorAuthType.NONE, 500, 500, true,
                RestProtocolConfig.empty(),
                new LdapProtocolConfig("ldaps://127.0.0.1:1", "dc=local", "(objectClass=*)", "SUBTREE", 10),
                SqlProtocolConfig.empty(), WebSocketProtocolConfig.empty(),
                AuthConfig.empty(), FieldMappingConfig.empty(), Map.of(), true, ReconciliationPolicy.DEFAULT), 0))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> ldap.fetchRecords(new CustomConnectorDefinition(
                1L, "LDAPS", "LDAPS", CustomConnectorCategory.OTHER, true,
                CustomConnectorProtocol.LDAP, CustomConnectorAuthType.SIMPLE_BIND, 500, 500, true,
                RestProtocolConfig.empty(),
                new LdapProtocolConfig("ldaps://127.0.0.1:1", "dc=local", "(objectClass=*)", "SUBTREE", 10),
                SqlProtocolConfig.empty(), WebSocketProtocolConfig.empty(),
                AuthConfig.empty(), FieldMappingConfig.empty(), Map.of(), true, ReconciliationPolicy.DEFAULT), 0))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> ldap.fetchRecords(new CustomConnectorDefinition(
                1L, "LDAPS", "LDAPS", CustomConnectorCategory.OTHER, true,
                CustomConnectorProtocol.LDAP, CustomConnectorAuthType.BASIC, 500, 500, true,
                RestProtocolConfig.empty(),
                new LdapProtocolConfig("ldaps://127.0.0.1:1", "dc=local", "(objectClass=*)", "SUBTREE", 10),
                SqlProtocolConfig.empty(), WebSocketProtocolConfig.empty(),
                new AuthConfig("reader", "", "", "", "", "", "", "", "", Map.of(), "", "", "", "", ""),
                FieldMappingConfig.empty(), Map.of("password", "secret"), true, ReconciliationPolicy.DEFAULT), 0))
                .isInstanceOf(IllegalStateException.class);

        com.parkpulse.integration.custom.adapter.SqlCustomConnectorAdapter sql =
                new com.parkpulse.integration.custom.adapter.SqlCustomConnectorAdapter(objectMapper);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> sql.fetchRecords(new CustomConnectorDefinition(
                1L, "SQL", "SQL", CustomConnectorCategory.OTHER, true,
                CustomConnectorProtocol.SQL, CustomConnectorAuthType.NONE, 500, 500, false,
                RestProtocolConfig.empty(), LdapProtocolConfig.empty(),
                new SqlProtocolConfig("POSTGRESQL", "", 5432, "db", "invalid://url", "SELECT 1", 5, 10),
                WebSocketProtocolConfig.empty(), AuthConfig.empty(), FieldMappingConfig.empty(),
                Map.of(), true, ReconciliationPolicy.DEFAULT), 0))
                .isInstanceOf(IllegalArgumentException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> sql.fetchRecords(new CustomConnectorDefinition(
                1L, "SQL", "SQL", CustomConnectorCategory.OTHER, true,
                CustomConnectorProtocol.SQL, CustomConnectorAuthType.NONE, 500, 500, false,
                RestProtocolConfig.empty(), LdapProtocolConfig.empty(),
                new SqlProtocolConfig("POSTGRESQL", " ", 5432, "db", "", "SELECT 1", 5, 10),
                WebSocketProtocolConfig.empty(), AuthConfig.empty(), FieldMappingConfig.empty(),
                Map.of(), true, ReconciliationPolicy.DEFAULT), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
