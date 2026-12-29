package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.config.DivergenceProperties;
import com.parkpulse.domain.CustomConnectorAuthType;
import com.parkpulse.domain.CustomConnectorCategory;
import com.parkpulse.domain.CustomConnectorConfig;
import com.parkpulse.domain.CustomConnectorProtocol;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.SyncRun;
import com.parkpulse.integration.custom.AuthConfig;
import com.parkpulse.integration.custom.CustomConnectorDefinition;
import com.parkpulse.integration.custom.FieldMappingConfig;
import com.parkpulse.integration.custom.LdapProtocolConfig;
import com.parkpulse.integration.custom.RawAssetRecord;
import com.parkpulse.integration.custom.RestProtocolConfig;
import com.parkpulse.integration.custom.SqlProtocolConfig;
import com.parkpulse.integration.custom.WebSocketProtocolConfig;
import com.parkpulse.integration.custom.adapter.LdapCustomConnectorAdapter;
import com.parkpulse.integration.custom.adapter.WebSocketCustomConnectorAdapter;
import com.parkpulse.integration.custom.mapping.UniversalAssetSnapshotMapper;
import com.parkpulse.integration.dns.DnsMachineLookupService;
import com.parkpulse.integration.dns.DnsSnapshotMapper;
import com.parkpulse.repository.CustomConnectorConfigRepository;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.repository.SourceRecordRepository;
import com.parkpulse.repository.SyncRunRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class MoreCustomCoverageTest {

    private static final Instant NOW = Instant.parse("2026-12-29T10:00:00Z");
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void machineDetailServiceShouldBuildCustomRecordViewsAndExternalUrls() {
        DivergenceDetectionService divService = mock(DivergenceDetectionService.class);
        SourceRecordRepository recRepo = mock(SourceRecordRepository.class);
        MachineRepository machineRepo = mock(MachineRepository.class);
        DnsConnectorConfigService dnsCfg = mock(DnsConnectorConfigService.class);
        DnsMachineLookupService dnsLookup = mock(DnsMachineLookupService.class);
        DnsSnapshotMapper dnsMapper = mock(DnsSnapshotMapper.class);
        ReconciliationService recService = mock(ReconciliationService.class);
        GlpiConnectorConfigService glpiCfg = mock(GlpiConnectorConfigService.class);
        CustomConnectorConfigRepository customRepo = mock(CustomConnectorConfigRepository.class);

        Machine m = new Machine("PC-01", "PC-01", InactivityBand.ACTIVE, NOW);
        ReflectionTestUtils.setField(m, "id", 1L);
        m.updateSecondaryIdentifiers("pc-01.corp.local", "SN", "AA:BB:CC:DD:EE:FF", NOW);

        SourceRecord customRec = new SourceRecord(m, "EDR_ONE", "ACTIVE", NOW, "{\"externalId\":\"ext-9\"}", NOW);
        SourceRecord customNoExt = new SourceRecord(m, "EDR_TWO", "ACTIVE", NOW, "{\"id\":42}", NOW);
        SourceRecord customBadJson = new SourceRecord(m, "EDR_THREE", "ACTIVE", NOW, "{invalid", NOW);
        SourceRecord adRec = new SourceRecord(m, SourceType.AD, "ACTIVE", NOW.minusSeconds(3600), "{}", NOW);

        CustomConnectorConfig cfg1 = new CustomConnectorConfig("EDR_ONE", NOW);
        cfg1.updateSettings("EDR One", CustomConnectorCategory.EDR_ANTIVIRUS, null, true,
                CustomConnectorProtocol.REST, CustomConnectorAuthType.NONE,
                "https://edr.example.com/host/{externalId}?h={hostname}", 5000, 15000, false,
                "{}", "{}", "{}", null, false, true, true, true, true, true, NOW);

        CustomConnectorConfig cfg2 = new CustomConnectorConfig("EDR_TWO", NOW);
        cfg2.updateSettings("EDR Two", CustomConnectorCategory.MDM, null, true,
                CustomConnectorProtocol.REST, CustomConnectorAuthType.NONE,
                "ftp://ignored/{id}", 5000, 15000, false,
                "{}", "{}", "{}", null, false, true, true, true, true, true, NOW);

        when(divService.detectForMachine(1L)).thenReturn(Optional.of(
                new MachineDivergence(m, java.util.Set.of(SourceType.AD), java.util.Set.of("AD", "EDR_ONE", "EDR_TWO", "EDR_THREE"),
                        java.util.Set.of(), List.of())));
        when(recRepo.findByMachineId(1L)).thenReturn(List.of(adRec, customRec, customNoExt, customBadJson));
        when(customRepo.findAll()).thenReturn(List.of(cfg1, cfg2));

        MachineDetailService service = new MachineDetailService(
                divService, recRepo, machineRepo, dnsCfg, dnsLookup, dnsMapper,
                recService, new DnsPayloadIpExtractor(objectMapper), glpiCfg,
                new GlpiMachineUrlBuilder(objectMapper), objectMapper, clock, customRepo);

        MachineDetail detail = service.findDetail(1L).orElseThrow();
        assertThat(detail.customRecords()).hasSize(3);
        assertThat(detail.customRecords().get(0).externalUrl())
                .isEqualTo("https://edr.example.com/host/ext-9?h=PC-01");
        assertThat(detail.customRecords().get(1).externalUrl()).isNull();
        assertThat(detail.customRecords().get(2).displayName()).isEqualTo("EDR_THREE");
        assertThat(detail.dnsOfflineEstimate()).isNotNull();
    }

    @Test
    void syncRunServiceShouldHandleDynamicKeysAndFallback() {
        SyncRunRepository repo = mock(SyncRunRepository.class);
        ReconciliationService rec = mock(ReconciliationService.class);
        SyncRunService service = new SyncRunService(repo, rec, clock);

        when(repo.save(any(SyncRun.class))).thenAnswer(inv -> {
            SyncRun r = inv.getArgument(0);
            ReflectionTestUtils.setField(r, "id", 100L);
            return r;
        });

        Map<String, Long> ids = service.startRunsByKeys(List.of("AD", "", "CUSTOM_1", "CUSTOM_1"));
        assertThat(ids).containsOnlyKeys("AD", "CUSTOM_1");
        assertThat(service.startRunsByKeys(List.of())).isEmpty();
        assertThat(service.resolveOrStartRunId("CUSTOM_1", Map.of("CUSTOM_1", 7L))).isEqualTo(7L);
        assertThat(service.resolveOrStartRunId("AD", Map.of(SourceType.AD, 8L))).isEqualTo(8L);
        assertThat(service.resolveOrStartRunId("OTHER", Map.of())).isEqualTo(100L);
    }

    @Test
    void adaptersAndMapperEdgeBranches() {
        UniversalAssetSnapshotMapper mapper = new UniversalAssetSnapshotMapper(objectMapper);
        assertThat(mapper.map("X", null, FieldMappingConfig.empty())).isEmpty();
        assertThat(mapper.map("X", new RawAssetRecord(Map.of("HOST", "pc-map-01", "STATUS", "1"), "not-json"),
                new FieldMappingConfig("$", "host", "", "", "", "", "status", "", "id",
                        "ISO_8601", "", "UTC", Map.of("1", "ACTIVE"), "", "")))
                .isPresent();
        assertThat(mapper.map("X", new RawAssetRecord(Map.of(), "{\"host\":\"pc-2\",\"st\":\"ok\"}"),
                new FieldMappingConfig("$", "host", "", "", "", "", "st", "", "",
                        "ISO_8601", "", "UTC", Map.of("other", "ACTIVE"), "", "")))
                .isPresent();

        LdapCustomConnectorAdapter ldap = new LdapCustomConnectorAdapter(objectMapper);
        assertThatThrownBy(() -> ldap.fetchRecords(new CustomConnectorDefinition(
                1L, "L", "L", CustomConnectorCategory.OTHER, true,
                CustomConnectorProtocol.LDAP, CustomConnectorAuthType.SIMPLE_BIND, 500, 500, false,
                RestProtocolConfig.empty(),
                new LdapProtocolConfig("", "", "", "ONELEVEL", 10),
                SqlProtocolConfig.empty(), WebSocketProtocolConfig.empty(),
                AuthConfig.empty(), FieldMappingConfig.empty(), Map.of(), true, ReconciliationPolicy.DEFAULT), 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ldap.fetchRecords(new CustomConnectorDefinition(
                1L, "L", "L", CustomConnectorCategory.OTHER, true,
                CustomConnectorProtocol.LDAP, CustomConnectorAuthType.SIMPLE_BIND, 500, 500, false,
                RestProtocolConfig.empty(),
                new LdapProtocolConfig("ldap://127.0.0.1:1", "dc=local", "(objectClass=computer)", "ONELEVEL", 10),
                SqlProtocolConfig.empty(), WebSocketProtocolConfig.empty(),
                new AuthConfig("cn=admin", "", "HEADER", "", "", "", "BODY", "", "POST", Map.of(), "", "", "", "", ""),
                FieldMappingConfig.empty(), Map.of("password", "bad"), true, ReconciliationPolicy.DEFAULT), 5))
                .isInstanceOf(IllegalStateException.class);

        WebSocketCustomConnectorAdapter ws = new WebSocketCustomConnectorAdapter(objectMapper);
        assertThatThrownBy(() -> ws.fetchRecords(new CustomConnectorDefinition(
                1L, "W", "W", CustomConnectorCategory.OTHER, true,
                CustomConnectorProtocol.WEBSOCKET, CustomConnectorAuthType.BASIC, 500, 500, true,
                RestProtocolConfig.empty(), LdapProtocolConfig.empty(), SqlProtocolConfig.empty(),
                new WebSocketProtocolConfig("", "", "", ""),
                AuthConfig.empty(), FieldMappingConfig.empty(), Map.of(), true, ReconciliationPolicy.DEFAULT), 0))
                .isInstanceOf(IllegalArgumentException.class);
        for (CustomConnectorAuthType auth : List.of(
                CustomConnectorAuthType.BASIC,
                CustomConnectorAuthType.BEARER_TOKEN,
                CustomConnectorAuthType.API_KEY,
                CustomConnectorAuthType.WS_AUTH_MESSAGE)) {
            assertThatThrownBy(() -> ws.fetchRecords(new CustomConnectorDefinition(
                    1L, "W", "W", CustomConnectorCategory.OTHER, true,
                    CustomConnectorProtocol.WEBSOCKET, auth, 500, 500, true,
                    RestProtocolConfig.empty(), LdapProtocolConfig.empty(), SqlProtocolConfig.empty(),
                    new WebSocketProtocolConfig("ws://127.0.0.1:1/ws", "{}", "$.action", "nodes"),
                    new AuthConfig("u", "X-Key", "HEADER", "", "", "", "BODY", "", "POST", Map.of(), "", "", "", "", ""),
                    FieldMappingConfig.empty(),
                    Map.of("password", "p", "token", "t", "apiKeyValue", "k", "authMessage", "{}"),
                    true, ReconciliationPolicy.DEFAULT), 5))
                    .isInstanceOf(IllegalStateException.class);
        }

        // Reflection check on DivergenceDetectionService helper with custom rules
        DivergenceProperties props = new DivergenceProperties(90);
        assertThat(props.dnsStaleDays()).isEqualTo(90);

        assertThat(CustomConnectorFormMapper.parseKeyValueLines(null)).isEmpty();
        assertThat(CustomConnectorFormMapper.parseKeyValueLines("  \n a=1 \n b:2")).hasSize(2);
        assertThat(CustomConnectorFormMapper.formatKeyValueLines(null)).isEmpty();
        assertThat(CustomConnectorFormMapper.formatKeyValueLines(Map.of("a", "1", "b", "2"))).contains("a=1");
    }
}
