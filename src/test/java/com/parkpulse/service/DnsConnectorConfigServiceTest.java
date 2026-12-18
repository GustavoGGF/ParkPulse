package com.parkpulse.service;

import com.parkpulse.domain.DnsConnectorConfig;
import com.parkpulse.integration.dns.DnsConnectionTestResult;
import com.parkpulse.integration.dns.DnsLookupClient;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DnsConnectorConfigServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-18T12:00:00Z");

    @Mock
    private DnsConnectorConfigRepository repository;

    @Mock
    private DnsLookupClient lookupClient;

    @Test
    void fallsBackToEnvPropertiesWhenDatabaseIsEmpty() {
        DnsProperties env = new DnsProperties(true, "10.0.0.2", 53, "corp.local", "10.0.0.0/24", 2500);
        DnsConnectorConfigService service = new DnsConnectorConfigService(
                repository, env, lookupClient, Clock.fixed(NOW, ZoneOffset.UTC));
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.empty());

        DnsConnectorForm form = service.getForm();
        Optional<DnsProperties> runtime = service.resolveRuntimeSettings();

        assertThat(form.isEnabled()).isTrue();
        assertThat(form.getServer()).isEqualTo("10.0.0.2");
        assertThat(runtime).isPresent();
        assertThat(runtime.get().server()).isEqualTo("10.0.0.2");
    }

    @Test
    void savesAndResolvesFromDatabase() {
        DnsProperties env = new DnsProperties(false, "", 53, "", "", 3000);
        DnsConnectorConfigService service = new DnsConnectorConfigService(
                repository, env, lookupClient, Clock.fixed(NOW, ZoneOffset.UTC));
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.empty());

        DnsConnectorForm form = new DnsConnectorForm();
        form.setEnabled(true);
        form.setServer("192.168.10.5");
        form.setPort(53);
        form.setDefaultZone("corp.local");
        form.setTimeoutMs(3000);

        service.save(form);

        ArgumentCaptor<DnsConnectorConfig> captor = ArgumentCaptor.forClass(DnsConnectorConfig.class);
        verify(repository).save(captor.capture());
        assertThat(captor.getValue().getServer()).isEqualTo("192.168.10.5");
        assertThat(captor.getValue().isEnabled()).isTrue();
    }

    @Test
    void delegatesTestConnectionToLookupClient() {
        DnsProperties env = new DnsProperties(false, "", 53, "", "", 3000);
        DnsConnectorConfigService service = new DnsConnectorConfigService(
                repository, env, lookupClient, Clock.fixed(NOW, ZoneOffset.UTC));
        when(lookupClient.testConnection(any())).thenReturn(new DnsConnectionTestResult(true, "OK"));

        DnsConnectorForm form = new DnsConnectorForm();
        form.setServer("192.168.1.10");
        form.setPort(53);

        DnsConnectionTestResult result = service.testConnection(form);

        assertThat(result.success()).isTrue();
        assertThat(result.message()).isEqualTo("OK");
    }

    @Test
    void updatesExistingConfigAndReturnsEmptyWhenDisabledInDb() {
        DnsProperties env = new DnsProperties(false, "", 53, "", "", 3000);
        DnsConnectorConfigService service = new DnsConnectorConfigService(
                repository, env, lookupClient, Clock.fixed(NOW, ZoneOffset.UTC));
        DnsConnectorConfig existing = new DnsConnectorConfig(false, "10.0.0.1", 53, "corp.local", null, 3000, NOW);
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.of(existing));

        assertThat(service.isEnabled()).isFalse();
        assertThat(service.getForm().getServer()).isEqualTo("10.0.0.1");

        DnsConnectorForm update = new DnsConnectorForm();
        update.setEnabled(true);
        update.setServer("10.0.0.2");
        update.setPort(5353);
        update.setTimeoutMs(4000);
        service.save(update);

        verify(repository).save(existing);
        assertThat(existing.getServer()).isEqualTo("10.0.0.2");
        assertThat(existing.isEnabled()).isTrue();
    }

    @Test
    void returnsEmptyRuntimeSettingsWhenEnvDisabledOrUnconfigured() {
        DnsProperties env = new DnsProperties(false, "", 0, null, null, 0);
        DnsConnectorConfigService service = new DnsConnectorConfigService(
                repository, env, lookupClient, Clock.fixed(NOW, ZoneOffset.UTC));
        when(repository.findTopByOrderByIdAsc()).thenReturn(Optional.empty());

        assertThat(service.resolveRuntimeSettings()).isEmpty();
        assertThat(service.isEnabled()).isFalse();
        assertThat(service.getForm().getPort()).isEqualTo(53);
        assertThat(service.getForm().getTimeoutMs()).isEqualTo(3000);
    }
}
