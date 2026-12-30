package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.parkpulse.domain.MeshCentralConnectorConfig;
import com.parkpulse.integration.meshcentral.MeshCentralConnectionTestResult;
import com.parkpulse.integration.meshcentral.MeshCentralConnectionTester;
import com.parkpulse.integration.meshcentral.MeshCentralProperties;
import com.parkpulse.repository.MeshCentralConnectorConfigRepository;
import com.parkpulse.security.SecretCipherService;
import com.parkpulse.web.MeshCentralConnectorForm;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class MeshCentralConnectorConfigServiceTest {

    private MeshCentralConnectorConfigRepository repository;
    private SecretCipherService cipherService;
    private MeshCentralProperties fallbackProperties;
    private MeshCentralConnectionTester connectionTester;
    private MeshCentralConnectorConfigService service;

    @BeforeEach
    void setUp() {
        repository = mock(MeshCentralConnectorConfigRepository.class);
        cipherService = mock(SecretCipherService.class);
        connectionTester = mock(MeshCentralConnectionTester.class);
        fallbackProperties = new MeshCentralProperties(
                true, "wss://env.mesh.local/control.ashx", "env-token", "env-user", "env-pass", 4000, 12000);
        Clock fixedClock = Clock.fixed(Instant.parse("2026-12-18T16:00:00Z"), ZoneOffset.UTC);
        service = new MeshCentralConnectorConfigService(
                repository, cipherService, fallbackProperties, connectionTester, fixedClock);
    }

    @Test
    void shouldFallbackToPropertiesWhenNoDatabaseConfigExists() {
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.empty());

        MeshCentralConnectorForm form = service.getForm();

        assertThat(form.isEnabled()).isTrue();
        assertThat(form.getUrl()).isEqualTo("wss://env.mesh.local/control.ashx");
        assertThat(form.isHasAuthToken()).isTrue();
        assertThat(form.isHasPassword()).isTrue();
        assertThat(form.getAuthToken()).isNull();
        assertThat(service.isEnabled()).isTrue();
        assertThat(service.resolveRuntimeSettings()).contains(fallbackProperties);
    }

    @Test
    void shouldPersistEncryptedSecretsAndPreserveExistingOnesWhenBlank() {
        MeshCentralConnectorConfig existing = new MeshCentralConnectorConfig();
        existing.setAuthTokenEncrypted("enc-old-token");
        existing.setPasswordEncrypted("enc-old-pass");
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.of(existing));
        when(cipherService.encrypt("new-token")).thenReturn("enc-new-token");

        MeshCentralConnectorForm form = new MeshCentralConnectorForm();
        form.setEnabled(true);
        form.setUrl(" wss://db.mesh.local/control.ashx ");
        form.setAuthToken("new-token");
        form.setPassword("   ");
        form.setUsername("reader");
        form.setConnectTimeoutMs(3000);
        form.setReadTimeoutMs(9000);

        service.save(form);

        ArgumentCaptor<MeshCentralConnectorConfig> captor = ArgumentCaptor.forClass(MeshCentralConnectorConfig.class);
        verify(repository).save(captor.capture());
        MeshCentralConnectorConfig saved = captor.getValue();
        assertThat(saved.getUrl()).isEqualTo("wss://db.mesh.local/control.ashx");
        assertThat(saved.getAuthTokenEncrypted()).isEqualTo("enc-new-token");
        assertThat(saved.getPasswordEncrypted()).isEqualTo("enc-old-pass");
        assertThat(saved.getUpdatedAt()).isEqualTo(Instant.parse("2026-12-18T16:00:00Z"));
    }

    @Test
    void shouldResolveRuntimeSettingsFromDatabaseAndTestConnection() {
        MeshCentralConnectorConfig config = new MeshCentralConnectorConfig();
        config.setEnabled(true);
        config.setUrl("wss://db.mesh.local/control.ashx");
        config.setAuthTokenEncrypted("enc-token");
        config.setConnectTimeoutMs(5000);
        config.setReadTimeoutMs(15000);
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.of(config));
        when(cipherService.decrypt("enc-token")).thenReturn("plain-token");
        when(connectionTester.test(any())).thenReturn(MeshCentralConnectionTestResult.ok("OK", 25));

        Optional<MeshCentralProperties> runtime = service.resolveRuntimeSettings();
        assertThat(runtime).isPresent();
        assertThat(runtime.get().url()).isEqualTo("wss://db.mesh.local/control.ashx");
        assertThat(runtime.get().authToken()).isEqualTo("plain-token");

        MeshCentralConnectorForm form = new MeshCentralConnectorForm();
        form.setUrl("wss://db.mesh.local/control.ashx");
        MeshCentralConnectionTestResult result = service.testConnection(form);
        assertThat(result.success()).isTrue();
        assertThat(result.latencyMs()).isEqualTo(25);
    }

    @Test
    void shouldReturnEmptyWhenDatabaseConfigIsDisabledOrIncomplete() {
        MeshCentralConnectorConfig disabled = new MeshCentralConnectorConfig();
        disabled.setEnabled(false);
        disabled.setUrl("wss://db.mesh.local/control.ashx");
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.of(disabled));

        assertThat(service.resolveRuntimeSettings()).isEmpty();
        assertThat(service.isEnabled()).isFalse();

        MeshCentralConnectorConfig incomplete = new MeshCentralConnectorConfig();
        incomplete.setEnabled(true);
        incomplete.setUrl("wss://db.mesh.local/control.ashx");
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.of(incomplete));

        assertThat(service.resolveRuntimeSettings()).isEmpty();
    }

    @Test
    void shouldUseFallbackSecretsWhenTestingWithoutDatabaseConfig() {
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.empty());
        when(connectionTester.test(any())).thenReturn(MeshCentralConnectionTestResult.ok("OK", 10));

        MeshCentralConnectorForm form = new MeshCentralConnectorForm();
        form.setUrl("wss://env.mesh.local/control.ashx");
        form.setUsername("env-user");
        form.setConnectTimeoutMs(0);
        form.setReadTimeoutMs(0);

        MeshCentralConnectionTestResult result = service.testConnection(form);

        assertThat(result.success()).isTrue();
        assertThat(result.latencyMs()).isEqualTo(10);
    }

    @Test
    void shouldLoadFormFromDatabaseWhenPersisted() {
        MeshCentralConnectorConfig config = new MeshCentralConnectorConfig();
        config.setEnabled(true);
        config.setUrl("wss://db.mesh.local/control.ashx");
        config.setUsername("reader");
        config.setAuthTokenEncrypted("enc-token");
        config.setPasswordEncrypted("enc-pass");
        config.setConnectTimeoutMs(4000);
        config.setReadTimeoutMs(10000);
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.of(config));

        MeshCentralConnectorForm form = service.getForm();

        assertThat(form.isEnabled()).isTrue();
        assertThat(form.getUrl()).isEqualTo("wss://db.mesh.local/control.ashx");
        assertThat(form.getUsername()).isEqualTo("reader");
        assertThat(form.isHasAuthToken()).isTrue();
        assertThat(form.isHasPassword()).isTrue();
        assertThat(form.getConnectTimeoutMs()).isEqualTo(4000);
        assertThat(form.getReadTimeoutMs()).isEqualTo(10000);
    }

    @Test
    void shouldTestSavedConnectionFromDatabaseFallbackAndUnconfigured() {
        MeshCentralConnectorConfig config = new MeshCentralConnectorConfig();
        config.setEnabled(false);
        config.setUrl("wss://db.mesh.local/control.ashx");
        config.setAuthTokenEncrypted("enc-token");
        config.setConnectTimeoutMs(4000);
        config.setReadTimeoutMs(10000);
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.of(config));
        when(cipherService.decrypt("enc-token")).thenReturn("plain-token");
        when(connectionTester.test(any())).thenReturn(MeshCentralConnectionTestResult.ok("DB_OK", 15));

        MeshCentralConnectionTestResult dbResult = service.testSavedConnection();
        assertThat(dbResult.success()).isTrue();
        assertThat(dbResult.message()).isEqualTo("DB_OK");

        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.empty());
        when(connectionTester.test(fallbackProperties)).thenReturn(MeshCentralConnectionTestResult.ok("ENV_OK", 20));
        MeshCentralConnectionTestResult envResult = service.testSavedConnection();
        assertThat(envResult.success()).isTrue();
        assertThat(envResult.message()).isEqualTo("ENV_OK");

        MeshCentralConnectorConfigService unconfiguredService = new MeshCentralConnectorConfigService(
                repository, cipherService, new MeshCentralProperties(false, "", null, null, null, 1000, 1000),
                connectionTester, Clock.fixed(Instant.parse("2026-12-18T16:00:00Z"), ZoneOffset.UTC));
        MeshCentralConnectionTestResult unconfiguredResult = unconfiguredService.testSavedConnection();
        assertThat(unconfiguredResult.success()).isFalse();
        assertThat(unconfiguredResult.message()).contains("Salve a configuração");
    }

    @Test
    void shouldRejectDisallowedSavedUrlWithoutCallingConnectionTester() {
        MeshCentralConnectorConfig config = new MeshCentralConnectorConfig();
        config.setEnabled(true);
        config.setUrl("ws://169.254.169.254/control.ashx");
        config.setAuthTokenEncrypted("enc-token");
        config.setConnectTimeoutMs(4000);
        config.setReadTimeoutMs(10000);
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.of(config));
        when(cipherService.decrypt("enc-token")).thenReturn("plain-token");

        MeshCentralConnectionTestResult result = service.testSavedConnection();

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("inválida ou não permitida");
        verifyNoInteractions(connectionTester);
    }

    @Test
    void shouldRejectDisallowedFormUrlInTestConnectionWithoutCallingConnectionTester() {
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.empty());

        MeshCentralConnectorForm form = new MeshCentralConnectorForm();
        form.setUrl("ws://169.254.169.254/control.ashx");

        MeshCentralConnectionTestResult result = service.testConnection(form);

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("inválida ou não permitida");
        verifyNoInteractions(connectionTester);
    }

    @Test
    void shouldRejectDisallowedUrlOnSaveWithoutPersisting() {
        MeshCentralConnectorForm form = new MeshCentralConnectorForm();
        form.setEnabled(true);
        form.setUrl("ws://169.254.169.254/control.ashx");

        assertThatThrownBy(() -> service.save(form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not allowed");
        verify(repository, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void shouldReturnEmptyRuntimeSettingsWhenPersistedUrlIsDisallowed() {
        MeshCentralConnectorConfig config = new MeshCentralConnectorConfig();
        config.setEnabled(true);
        config.setUrl("ws://169.254.169.254/control.ashx");
        config.setAuthTokenEncrypted("enc-token");
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.of(config));

        assertThat(service.resolveRuntimeSettings()).isEmpty();
    }
}
