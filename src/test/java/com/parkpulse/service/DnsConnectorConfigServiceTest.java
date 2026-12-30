package com.parkpulse.service;

import com.parkpulse.domain.DnsConnectorConfig;
import com.parkpulse.integration.dns.DnsConnectionTestResult;
import com.parkpulse.integration.dns.DnsLookupClient;
import com.parkpulse.integration.dns.DnsManagerClient;
import com.parkpulse.integration.dns.DnsProperties;
import com.parkpulse.repository.DnsConnectorConfigRepository;
import com.parkpulse.web.DnsConnectorForm;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DnsConnectorConfigServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-18T12:00:00Z");

    @Mock
    private DnsConnectorConfigRepository repository;

    @Mock
    private DnsLookupClient lookupClient;

    @Mock
    private DnsManagerClient dnsManagerClient;

    @Test
    void fallsBackToEnvPropertiesWhenDatabaseIsEmpty() {
        DnsProperties env = new DnsProperties(
                true, "10.0.0.2", 53, "corp.local", "10.0.0.0/24", 2500,
                true, 5986, true, "admin", "secret", true);
        DnsConnectorConfigService service = new DnsConnectorConfigService(
                repository, env, lookupClient, dnsManagerClient, Clock.fixed(NOW, ZoneOffset.UTC));
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.empty());

        DnsConnectorForm form = service.getForm();
        Optional<DnsProperties> runtime = service.resolveRuntimeSettings();

        assertThat(form.isEnabled()).isTrue();
        assertThat(form.getServer()).isEqualTo("10.0.0.2");
        assertThat(form.isWinrmEnabled()).isTrue();
        assertThat(form.getWinrmPort()).isEqualTo(5986);
        assertThat(form.isHasSavedWinrmPassword()).isTrue();
        assertThat(form.getWinrmPassword()).isEmpty();
        assertThat(runtime).isPresent();
        assertThat(runtime.get().server()).isEqualTo("10.0.0.2");
    }

    @Test
    void savesAndResolvesFromDatabase() {
        DnsProperties env = new DnsProperties(false, "", 53, "", "", 3000);
        DnsConnectorConfigService service = new DnsConnectorConfigService(
                repository, env, lookupClient, dnsManagerClient, Clock.fixed(NOW, ZoneOffset.UTC));
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.empty());

        DnsConnectorForm form = new DnsConnectorForm();
        form.setEnabled(true);
        form.setServer("192.168.10.5");
        form.setPort(53);
        form.setDefaultZone("corp.local");
        form.setTimeoutMs(3000);
        form.setWinrmEnabled(true);
        form.setWinrmPort(5986);
        form.setWinrmUseHttps(true);
        form.setWinrmUsername("CORP\\svc");
        form.setWinrmPassword("pwd");
        form.setWinrmTrustAllCerts(true);

        service.save(form);

        ArgumentCaptor<DnsConnectorConfig> captor = ArgumentCaptor.forClass(DnsConnectorConfig.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getServer()).isEqualTo("192.168.10.5");
        assertThat(captor.getValue().isEnabled()).isTrue();
        assertThat(captor.getValue().getWinrmUsername()).isEqualTo("CORP\\svc");
        assertThat(captor.getValue().getWinrmPassword()).isEqualTo("pwd");
    }

    @Test
    void updatesExistingConfigAndPreservesPasswordWhenBlank() {
        DnsProperties env = new DnsProperties(false, "", 53, "", "", 3000);
        DnsConnectorConfigService service = new DnsConnectorConfigService(
                repository, env, lookupClient, dnsManagerClient, Clock.fixed(NOW, ZoneOffset.UTC));
        DnsConnectorConfig existing = new DnsConnectorConfig(
                false, "10.0.0.1", 53, "corp.local", null, 3000,
                true, 5986, true, "admin", "kept-secret", true, NOW);
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.of(existing));

        assertThat(service.isEnabled()).isFalse();
        assertThat(service.getForm().isHasSavedWinrmPassword()).isTrue();

        DnsConnectorForm update = new DnsConnectorForm();
        update.setEnabled(true);
        update.setServer("10.0.0.2");
        update.setPort(5353);
        update.setTimeoutMs(4000);
        update.setWinrmEnabled(true);
        update.setWinrmPort(5986);
        update.setWinrmPassword("");
        service.save(update);

        verify(repository).save(existing);
        assertThat(existing.getServer()).isEqualTo("10.0.0.2");
        assertThat(existing.isEnabled()).isTrue();
        assertThat(existing.getWinrmPassword()).isEqualTo("kept-secret");
    }

    @Test
    void returnsEmptyRuntimeSettingsWhenEnvDisabledOrUnconfigured() {
        DnsProperties env = new DnsProperties(false, "", 0, null, null, 0);
        DnsConnectorConfigService service = new DnsConnectorConfigService(
                repository, env, lookupClient, dnsManagerClient, Clock.fixed(NOW, ZoneOffset.UTC));
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.empty());

        assertThat(service.resolveRuntimeSettings()).isEmpty();
        assertThat(service.isEnabled()).isFalse();
        assertThat(service.getForm().getPort()).isEqualTo(53);
        assertThat(service.getForm().getTimeoutMs()).isEqualTo(3000);
    }

    @Test
    void testsSavedConnectionForWinrmDnsFallbackAndUnconfigured() {
        DnsProperties emptyEnv = new DnsProperties(false, "", 53, "", "", 3000);
        DnsConnectorConfigService service = new DnsConnectorConfigService(
                repository, emptyEnv, lookupClient, dnsManagerClient, Clock.fixed(NOW, ZoneOffset.UTC));
        when(dnsManagerClient.testConnection(any())).thenReturn(new DnsConnectionTestResult(true, "WINRM_SAVED"));
        when(lookupClient.testConnection(any())).thenReturn(new DnsConnectionTestResult(true, "DNS_SAVED"));

        DnsConnectorConfig winrmCfg = new DnsConnectorConfig(
                false, "10.0.0.10", 53, "corp.local", null, 3000,
                true, 5986, true, "admin", "secret", true, NOW);
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.of(winrmCfg));
        assertThat(service.testSavedConnection().message()).isEqualTo("WINRM_SAVED");

        DnsConnectorConfig dnsCfg = new DnsConnectorConfig(
                false, "10.0.0.11", 53, "corp.local", null, 3000,
                false, 5985, false, null, null, false, NOW);
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.of(dnsCfg));
        assertThat(service.testSavedConnection().message()).isEqualTo("DNS_SAVED");

        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.empty());
        DnsConnectionTestResult missing = service.testSavedConnection();
        assertThat(missing.success()).isFalse();
        assertThat(missing.message()).contains("Salve a configuração");
    }

    @Test
    void rejectsDisallowedServerOnSaveRuntimeAndTest() {
        DnsProperties emptyEnv = new DnsProperties(false, "", 53, "", "", 3000);
        DnsConnectorConfigService service = new DnsConnectorConfigService(
                repository, emptyEnv, lookupClient, dnsManagerClient, Clock.fixed(NOW, ZoneOffset.UTC));

        DnsConnectorForm form = new DnsConnectorForm();
        form.setEnabled(true);
        form.setServer("169.254.169.254");
        form.setPort(53);
        form.setTimeoutMs(3000);

        assertThatThrownBy(() -> service.save(form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not allowed");
        verify(repository, never()).save(any());

        DnsConnectorConfig disallowed = new DnsConnectorConfig(
                true, "169.254.169.254", 53, "corp.local", null, 3000,
                true, 5986, true, "admin", "secret", true, NOW);
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.of(disallowed));

        assertThat(service.resolveRuntimeSettings()).isEmpty();
        DnsConnectionTestResult testResult = service.testSavedConnection();
        assertThat(testResult.success()).isFalse();
        assertThat(testResult.message()).contains("inválido ou não permitido");
        verifyNoInteractions(dnsManagerClient, lookupClient);
    }
}
