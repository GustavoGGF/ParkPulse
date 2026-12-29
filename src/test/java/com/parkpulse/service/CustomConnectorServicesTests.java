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
import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.custom.CustomConnectorAdapter;
import com.parkpulse.integration.custom.CustomConnectorAdapterRegistry;
import com.parkpulse.integration.custom.CustomConnectorExecutionService;
import com.parkpulse.integration.custom.RawAssetRecord;
import com.parkpulse.integration.custom.mapping.UniversalAssetSnapshotMapper;
import com.parkpulse.repository.CustomConnectorConfigRepository;
import com.parkpulse.repository.MachineRepository;
import com.parkpulse.repository.SourceRecordRepository;
import com.parkpulse.security.SecretCipherService;
import com.parkpulse.web.CustomConnectorForm;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CustomConnectorServicesTests {

    private static final Instant NOW = Instant.parse("2026-12-29T10:00:00Z");
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void divergenceDetectionShouldEvaluateCustomConnectorRules() throws Exception {
        MachineRepository machineRepo = mock(MachineRepository.class);
        SourceRecordRepository recordRepo = mock(SourceRecordRepository.class);
        CustomConnectorConfigRepository customRepo = mock(CustomConnectorConfigRepository.class);

        Machine machine = new Machine("PC-01", "PC-01", InactivityBand.ACTIVE, NOW);
        setId(machine, 10L);
        SourceRecord adDisabled = new SourceRecord(machine, SourceType.AD, "DISABLED", NOW, "{}", NOW);
        SourceRecord customActive = new SourceRecord(machine, "CROWDSTRIKE", "ACTIVE", NOW, "{}", NOW);

        CustomConnectorConfig cfg = new CustomConnectorConfig("CROWDSTRIKE", NOW);
        cfg.updateSettings("CrowdStrike", CustomConnectorCategory.EDR_ANTIVIRUS, null, true,
                CustomConnectorProtocol.REST, CustomConnectorAuthType.BEARER_TOKEN, null,
                5000, 15000, false, "{}", "{}", "{}", null,
                true, true, true, true, true, true, NOW);

        when(machineRepo.findAll()).thenReturn(List.of(machine));
        when(recordRepo.findAll()).thenReturn(List.of(adDisabled, customActive));
        when(customRepo.findByEnabledTrueOrderByDisplayNameAsc()).thenReturn(List.of(cfg));

        DivergenceDetectionService service = new DivergenceDetectionService(
                machineRepo, recordRepo, new DnsPayloadIpExtractor(objectMapper),
                new DivergenceProperties(90), clock, customRepo);

        List<MachineDivergence> detected = service.detectAll();
        assertThat(detected).hasSize(1);
        assertThat(detected.get(0).divergences())
                .contains(DivergenceType.DISABLED_IN_AD_ACTIVE_IN_CUSTOM_CONNECTOR);
        assertThat(detected.get(0).customDivergences())
                .extracting(CustomConnectorDivergence::displayName)
                .containsExactly("CrowdStrike");
        assertThat(service.findByFilter(new DivergenceFilter(null, null, null, "CROWDSTRIKE", null)))
                .hasSize(1);
    }

    @Test
    void configServiceShouldRejectReservedKeyAndPreserveSecretsOnUpdate() {
        CustomConnectorConfigRepository customRepo = mock(CustomConnectorConfigRepository.class);
        SourceRecordRepository recordRepo = mock(SourceRecordRepository.class);
        ReconciliationService recService = mock(ReconciliationService.class);
        SecretCipherService cipher = new SecretCipherService("test-encryption-key-1234567890");
        CustomConnectorFormMapper formMapper = new CustomConnectorFormMapper(objectMapper);
        CustomConnectorExecutionService execService = new CustomConnectorExecutionService(
                customRepo, new CustomConnectorAdapterRegistry(List.of()),
                new UniversalAssetSnapshotMapper(objectMapper), cipher, objectMapper);
        CustomConnectorConfigService service = new CustomConnectorConfigService(
                customRepo, recordRepo, recService, formMapper, execService, cipher, objectMapper, clock);

        CustomConnectorForm reserved = new CustomConnectorForm();
        reserved.setSourceKey("AD");
        reserved.setDisplayName("AD Duplicate");
        assertThatThrownBy(() -> service.create(reserved)).isInstanceOf(IllegalArgumentException.class);

        CustomConnectorForm valid = new CustomConnectorForm();
        valid.setSourceKey("sentinel_one");
        valid.setDisplayName("SentinelOne");
        valid.setProtocol(CustomConnectorProtocol.REST);
        valid.setAuthType(CustomConnectorAuthType.BEARER_TOKEN);
        valid.setAuthToken("secret-tok");
        when(customRepo.existsBySourceKey("SENTINEL_ONE")).thenReturn(false);
        when(customRepo.save(any(CustomConnectorConfig.class))).thenAnswer(inv -> inv.getArgument(0));

        CustomConnectorConfig created = service.create(valid);
        assertThat(created.getSourceKey()).isEqualTo("SENTINEL_ONE");
        assertThat(created.getEncryptedSecrets()).isNotBlank().doesNotContain("secret-tok");

        when(customRepo.findById(1L)).thenReturn(Optional.of(created));
        CustomConnectorForm edit = formMapper.toForm(created);
        edit.setAuthToken("");
        CustomConnectorConfig updated = service.update(1L, edit);
        assertThat(execService.decryptSecrets(updated.getEncryptedSecrets()).get("token")).isEqualTo("secret-tok");
    }

    @Test
    void testServiceShouldReturnMappedPreviewSnapshots() {
        CustomConnectorConfigRepository customRepo = mock(CustomConnectorConfigRepository.class);
        CustomConnectorAdapter fakeAdapter = mock(CustomConnectorAdapter.class);
        when(fakeAdapter.protocol()).thenReturn(CustomConnectorProtocol.REST);
        when(fakeAdapter.fetchRecords(any(), any(Integer.class)))
                .thenReturn(List.of(new RawAssetRecord(Map.of(), "{\"hostname\":\"PC-TEST-01\",\"status\":\"ONLINE\"}")));

        SecretCipherService cipher = new SecretCipherService("test-encryption-key-1234567890");
        CustomConnectorFormMapper formMapper = new CustomConnectorFormMapper(objectMapper);
        CustomConnectorAdapterRegistry registry = new CustomConnectorAdapterRegistry(List.of(fakeAdapter));
        UniversalAssetSnapshotMapper snapshotMapper = new UniversalAssetSnapshotMapper(objectMapper);
        CustomConnectorExecutionService execService = new CustomConnectorExecutionService(
                customRepo, registry, snapshotMapper, cipher, objectMapper);
        CustomConnectorTestService testService = new CustomConnectorTestService(
                customRepo, formMapper, execService, registry, snapshotMapper);

        CustomConnectorForm form = new CustomConnectorForm();
        form.setSourceKey("DEMO_EDR");
        form.setProtocol(CustomConnectorProtocol.REST);
        CustomConnectorTestResult result = testService.test(form);
        assertThat(result.success()).isTrue();
        assertThat(result.rawCount()).isEqualTo(1);
        assertThat(result.sampleSnapshots()).hasSize(1);
        assertThat(result.sampleSnapshots().get(0).normalizedHostname()).isEqualTo("PC-TEST-01");
    }

    private static void setId(Object target, Long id) throws Exception {
        Field field = target.getClass().getDeclaredField("id");
        field.setAccessible(true);
        field.set(target, id);
    }
}
