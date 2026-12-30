package com.parkpulse.service;

import com.parkpulse.domain.AdConnectorConfig;
import com.parkpulse.integration.ad.AdConnectionSettings;
import com.parkpulse.repository.AdConnectorConfigRepository;
import com.parkpulse.security.SecretCipherService;
import com.parkpulse.web.AdConnectorForm;
import java.time.Clock;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Serviço de gerenciamento da configuração do conector Active Directory (LDAP),
 * responsável por persistência, criptografia da senha de bind e resolução em tempo de execução.
 */
@Service
public class AdConnectorConfigService {

    private final AdConnectorConfigRepository repository;
    private final SecretCipherService cipherService;
    private final Clock clock;

    public AdConnectorConfigService(
            AdConnectorConfigRepository repository,
            SecretCipherService cipherService,
            Clock clock) {
        this.repository = repository;
        this.cipherService = cipherService;
        this.clock = clock;
    }

    /** Carrega o formulário preenchido com a configuração salva (sem expor a senha). */
    @Transactional(readOnly = true)
    public AdConnectorForm getForm() {
        AdConnectorForm form = new AdConnectorForm();
        repository.findFirstByOrderByIdAsc().ifPresent(config -> {
            form.setEnabled(config.isEnabled());
            form.setLdapUrl(config.getLdapUrl());
            form.setBaseDn(config.getBaseDn());
            form.setBindDn(config.getBindDn());
            form.setSearchFilter(config.getSearchFilter());
            form.setConnectionTimeoutMs(config.getConnectionTimeoutMs());
            form.setReadTimeoutMs(config.getReadTimeoutMs());
            form.setPageSize(config.getPageSize());
        });
        return form;
    }

    /** Indica se já existe uma senha criptografada salva no banco de dados. */
    @Transactional(readOnly = true)
    public boolean hasSavedPassword() {
        return repository.findFirstByOrderByIdAsc()
                .map(AdConnectorConfig::getBindPasswordEncrypted)
                .filter(pwd -> !pwd.isBlank())
                .isPresent();
    }

    /** Salva ou atualiza a configuração do conector AD, preservando a senha se vier em branco. */
    @Transactional
    public AdConnectorConfig save(AdConnectorForm form) {
        AdConnectorConfig config = repository.findFirstByOrderByIdAsc()
                .orElseGet(AdConnectorConfig::new);
        config.setEnabled(form.isEnabled());
        config.setLdapUrl(form.getLdapUrl().trim());
        config.setBaseDn(form.getBaseDn().trim());
        config.setBindDn(form.getBindDn().trim());
        config.setSearchFilter(form.getSearchFilter().trim());
        config.setConnectionTimeoutMs(form.getConnectionTimeoutMs());
        config.setReadTimeoutMs(form.getReadTimeoutMs());
        config.setPageSize(form.getPageSize());
        if (form.getBindPassword() != null && !form.getBindPassword().isBlank()) {
            config.setBindPasswordEncrypted(cipherService.encrypt(form.getBindPassword()));
        }
        config.setUpdatedAt(clock.instant());
        return repository.save(config);
    }

    /** Indica se o conector Active Directory está habilitado para sincronização. */
    @Transactional(readOnly = true)
    public boolean isEnabled() {
        return repository.findFirstByOrderByIdAsc()
                .map(AdConnectorConfig::isEnabled)
                .orElse(false);
    }

    /** Retorna as configurações descriptografadas para execução da rota Camel quando habilitado. */
    @Transactional(readOnly = true)
    public Optional<AdConnectionSettings> resolveRuntimeSettings() {
        return repository.findFirstByOrderByIdAsc()
                .filter(AdConnectorConfig::isEnabled)
                .map(config -> new AdConnectionSettings(
                        config.getLdapUrl(),
                        config.getBaseDn(),
                        config.getBindDn(),
                        cipherService.decrypt(config.getBindPasswordEncrypted()),
                        config.getSearchFilter(),
                        config.getConnectionTimeoutMs(),
                        config.getReadTimeoutMs(),
                        config.getPageSize()));
    }

    /** Retorna as configurações salvas (mesmo desabilitadas) para teste de conexão imediato. */
    @Transactional(readOnly = true)
    public Optional<AdConnectionSettings> resolveSavedSettingsForTest() {
        return repository.findFirstByOrderByIdAsc()
                .map(config -> new AdConnectionSettings(
                        config.getLdapUrl(),
                        config.getBaseDn(),
                        config.getBindDn(),
                        config.getBindPasswordEncrypted() != null && !config.getBindPasswordEncrypted().isBlank()
                                ? cipherService.decrypt(config.getBindPasswordEncrypted())
                                : "",
                        config.getSearchFilter(),
                        config.getConnectionTimeoutMs(),
                        config.getReadTimeoutMs(),
                        config.getPageSize()));
    }

    /** Monta {@link AdConnectionSettings} a partir do formulário para teste de conexão imediato. */
    @Transactional(readOnly = true)
    public AdConnectionSettings resolveSettingsForTest(AdConnectorForm form) {
        String password = form.getBindPassword();
        if (password == null || password.isBlank()) {
            password = repository.findFirstByOrderByIdAsc()
                    .map(AdConnectorConfig::getBindPasswordEncrypted)
                    .map(cipherService::decrypt)
                    .orElse("");
        }
        return new AdConnectionSettings(
                form.getLdapUrl() != null ? form.getLdapUrl().trim() : "",
                form.getBaseDn() != null ? form.getBaseDn().trim() : "",
                form.getBindDn() != null ? form.getBindDn().trim() : "",
                password,
                form.getSearchFilter() != null ? form.getSearchFilter().trim() : "(objectClass=computer)",
                form.getConnectionTimeoutMs(),
                form.getReadTimeoutMs(),
                form.getPageSize());
    }
}
