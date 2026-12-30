package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.parkpulse.domain.AdConnectorConfig;
import com.parkpulse.integration.ad.AdConnectionSettings;
import com.parkpulse.repository.AdConnectorConfigRepository;
import com.parkpulse.security.SecretCipherService;
import com.parkpulse.web.AdConnectorForm;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AdConnectorConfigServiceTest {

    private AdConnectorConfigRepository repository;
    private SecretCipherService cipherService;
    private AdConnectorConfigService service;

    @BeforeEach
    void setUp() {
        repository = mock(AdConnectorConfigRepository.class);
        cipherService = new SecretCipherService("unit-test-key");
        Clock clock = Clock.fixed(Instant.parse("2026-12-18T12:00:00Z"), ZoneOffset.UTC);
        service = new AdConnectorConfigService(repository, cipherService, clock);
    }

    @Test
    void saveShouldEncryptPasswordAndPreserveWhenBlankOnUpdate() {
        AdConnectorForm initial = new AdConnectorForm();
        initial.setEnabled(true);
        initial.setLdapUrl("ldaps://dc01.corp.local:636");
        initial.setBaseDn("OU=Computers,DC=corp,DC=local");
        initial.setBindDn("CN=svc,DC=corp,DC=local");
        initial.setBindPassword("Secret123!");
        initial.setSearchFilter("(objectClass=computer)");

        when(repository.findFirstByOrderByIdAsc()).thenReturn(Optional.empty());
        when(repository.save(any(AdConnectorConfig.class))).thenAnswer(inv -> inv.getArgument(0));

        AdConnectorConfig saved = service.save(initial);
        String encryptedFirst = saved.getBindPasswordEncrypted();
        assertThat(cipherService.decrypt(encryptedFirst)).isEqualTo("Secret123!");

        AdConnectorForm updateWithoutPassword = new AdConnectorForm();
        updateWithoutPassword.setEnabled(false);
        updateWithoutPassword.setLdapUrl("ldaps://dc02.corp.local:636");
        updateWithoutPassword.setBaseDn("OU=Computers,DC=corp,DC=local");
        updateWithoutPassword.setBindDn("CN=svc,DC=corp,DC=local");
        updateWithoutPassword.setBindPassword("");
        updateWithoutPassword.setSearchFilter("(objectClass=computer)");

        when(repository.findFirstByOrderByIdAsc()).thenReturn(Optional.of(saved));
        AdConnectorConfig updated = service.save(updateWithoutPassword);

        assertThat(updated.getBindPasswordEncrypted()).isEqualTo(encryptedFirst);
        assertThat(updated.isEnabled()).isFalse();
    }

    @Test
    void resolveRuntimeSettingsAndTestSettingsShouldDecryptPassword() {
        AdConnectorConfig config = new AdConnectorConfig();
        config.setEnabled(true);
        config.setLdapUrl("ldap://dc01.corp.local:389");
        config.setBaseDn("DC=corp,DC=local");
        config.setBindDn("CN=svc,DC=corp,DC=local");
        config.setBindPasswordEncrypted(cipherService.encrypt("BindPass!"));
        config.setSearchFilter("(objectClass=computer)");
        config.setConnectionTimeoutMs(5000);
        config.setReadTimeoutMs(15000);
        config.setPageSize(500);

        when(repository.findFirstByOrderByIdAsc()).thenReturn(Optional.of(config));

        Optional<AdConnectionSettings> runtime = service.resolveRuntimeSettings();
        assertThat(runtime).isPresent();
        assertThat(runtime.get().bindPassword()).isEqualTo("BindPass!");
        assertThat(service.isEnabled()).isTrue();
        assertThat(service.hasSavedPassword()).isTrue();
        assertThat(service.getForm().getBindPassword()).isEmpty();

        AdConnectorForm testForm = new AdConnectorForm();
        testForm.setLdapUrl("ldap://dc01.corp.local:389");
        testForm.setBaseDn("DC=corp,DC=local");
        testForm.setBindDn("CN=svc,DC=corp,DC=local");
        testForm.setBindPassword("");
        AdConnectionSettings forTest = service.resolveSettingsForTest(testForm);
        assertThat(forTest.bindPassword()).isEqualTo("BindPass!");
    }

    @Test
    void resolveSavedSettingsForTestHandlesEncryptedBlankAndEmpty() {
        when(repository.findFirstByOrderByIdAsc()).thenReturn(Optional.empty());
        assertThat(service.resolveSavedSettingsForTest()).isEmpty();

        AdConnectorConfig withPassword = new AdConnectorConfig();
        withPassword.setEnabled(false);
        withPassword.setLdapUrl("ldaps://dc01.corp.local:636");
        withPassword.setBaseDn("DC=corp,DC=local");
        withPassword.setBindDn("CN=svc,DC=corp,DC=local");
        withPassword.setBindPasswordEncrypted(cipherService.encrypt("SavedPass!"));
        withPassword.setSearchFilter("(objectClass=computer)");
        withPassword.setConnectionTimeoutMs(5000);
        withPassword.setReadTimeoutMs(15000);
        withPassword.setPageSize(500);
        when(repository.findFirstByOrderByIdAsc()).thenReturn(Optional.of(withPassword));

        Optional<AdConnectionSettings> resolved = service.resolveSavedSettingsForTest();
        assertThat(resolved).isPresent();
        assertThat(resolved.get().bindPassword()).isEqualTo("SavedPass!");

        AdConnectorConfig blankPassword = new AdConnectorConfig();
        blankPassword.setLdapUrl("ldap://dc01.corp.local:389");
        blankPassword.setBaseDn("DC=corp,DC=local");
        blankPassword.setBindDn("CN=svc,DC=corp,DC=local");
        blankPassword.setBindPasswordEncrypted("   ");
        blankPassword.setSearchFilter("(objectClass=computer)");
        when(repository.findFirstByOrderByIdAsc()).thenReturn(Optional.of(blankPassword));

        assertThat(service.resolveSavedSettingsForTest()).get()
                .extracting(AdConnectionSettings::bindPassword)
                .isEqualTo("");
    }

    @Test
    void saveShouldRejectInjectedSearchFilterWithoutPersisting() {
        AdConnectorForm form = new AdConnectorForm();
        form.setEnabled(true);
        form.setLdapUrl("ldaps://dc01.corp.local:636");
        form.setBaseDn("OU=Computers,DC=corp,DC=local");
        form.setBindDn("CN=svc,DC=corp,DC=local");
        form.setSearchFilter("(objectClass=computer)(cn=*)");

        assertThatThrownBy(() -> service.save(form))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("single top-level");
        verify(repository, never()).save(any());
    }

    @Test
    void resolveRuntimeSettingsShouldReturnEmptyWhenPersistedFilterIsInvalid() {
        AdConnectorConfig config = new AdConnectorConfig();
        config.setEnabled(true);
        config.setLdapUrl("ldap://dc01.corp.local:389");
        config.setBaseDn("DC=corp,DC=local");
        config.setBindDn("CN=svc,DC=corp,DC=local");
        config.setBindPasswordEncrypted(cipherService.encrypt("BindPass!"));
        config.setSearchFilter("(objectClass=computer)(cn=*)");
        config.setConnectionTimeoutMs(5000);
        config.setReadTimeoutMs(15000);
        config.setPageSize(500);
        when(repository.findFirstByOrderByIdAsc()).thenReturn(Optional.of(config));

        assertThat(service.resolveRuntimeSettings()).isEmpty();
    }
}
