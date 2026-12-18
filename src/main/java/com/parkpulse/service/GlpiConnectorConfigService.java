package com.parkpulse.service;

import com.parkpulse.domain.GlpiConnectorConfig;
import com.parkpulse.integration.glpi.GlpiProperties;
import com.parkpulse.repository.GlpiConnectorConfigRepository;
import com.parkpulse.security.SecretCipherService;
import com.parkpulse.web.GlpiConnectorForm;
import java.time.Clock;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Serviço responsável por gerenciar a configuração do conector GLPI (banco de dados com fallback para env vars).
 */
@Service
public class GlpiConnectorConfigService {

    private final GlpiConnectorConfigRepository repository;
    private final SecretCipherService cipherService;
    private final GlpiProperties envProperties;
    private final Clock clock;

    public GlpiConnectorConfigService(
            GlpiConnectorConfigRepository repository,
            SecretCipherService cipherService,
            GlpiProperties envProperties,
            Clock clock) {
        this.repository = repository;
        this.cipherService = cipherService;
        this.envProperties = envProperties;
        this.clock = clock;
    }

    /** Retorna os dados atuais para preenchimento do formulário (sem expor os tokens salvos). */
    @Transactional(readOnly = true)
    public GlpiConnectorForm getForm() {
        GlpiConnectorForm form = new GlpiConnectorForm();
        Optional<GlpiConnectorConfig> saved = repository.findTopByOrderByIdAsc();
        if (saved.isPresent()) {
            GlpiConnectorConfig cfg = saved.get();
            form.setEnabled(cfg.isEnabled());
            form.setBaseUrl(cfg.getBaseUrl());
            form.setPageSize(cfg.getPageSize());
            form.setConnectTimeoutMs(cfg.getConnectTimeoutMs());
            form.setReadTimeoutMs(cfg.getReadTimeoutMs());
            return form;
        }
        form.setEnabled(envProperties.enabled());
        form.setBaseUrl(envProperties.baseUrl());
        form.setPageSize(envProperties.pageSize());
        form.setConnectTimeoutMs(envProperties.connectTimeoutMs());
        form.setReadTimeoutMs(envProperties.readTimeoutMs());
        return form;
    }

    /** Indica se já existem tokens criptografados salvos no banco de dados. */
    @Transactional(readOnly = true)
    public boolean hasSavedTokens() {
        return repository.findTopByOrderByIdAsc()
                .map(cfg -> hasText(cfg.getAppTokenEncrypted()) && hasText(cfg.getUserTokenEncrypted()))
                .orElse(false);
    }

    /** Persiste a configuração do conector GLPI criptografando os tokens informados. */
    @Transactional
    public void save(GlpiConnectorForm form) {
        Optional<GlpiConnectorConfig> existing = repository.findTopByOrderByIdAsc();
        String encryptedAppToken = resolveEncryptedToken(
                form.getAppToken(),
                existing.map(GlpiConnectorConfig::getAppTokenEncrypted).orElse(null));
        String encryptedUserToken = resolveEncryptedToken(
                form.getUserToken(),
                existing.map(GlpiConnectorConfig::getUserTokenEncrypted).orElse(null));

        String normalizedUrl = normalizeBaseUrl(form.getBaseUrl());
        if (existing.isPresent()) {
            existing.get().update(
                    form.isEnabled(),
                    normalizedUrl,
                    encryptedAppToken,
                    encryptedUserToken,
                    form.getPageSize(),
                    form.getConnectTimeoutMs(),
                    form.getReadTimeoutMs(),
                    clock.instant());
            repository.save(existing.get());
            return;
        }
        repository.save(new GlpiConnectorConfig(
                form.isEnabled(),
                normalizedUrl,
                encryptedAppToken,
                encryptedUserToken,
                form.getPageSize(),
                form.getConnectTimeoutMs(),
                form.getReadTimeoutMs(),
                clock.instant()));
    }

    /** Indica se o conector GLPI está habilitado e devidamente configurado. */
    @Transactional(readOnly = true)
    public boolean isEnabled() {
        return resolveRuntimeSettings().isPresent();
    }

    /** Resolve as configurações ativas do GLPI (banco de dados ou fallback para variáveis de ambiente). */
    @Transactional(readOnly = true)
    public Optional<GlpiProperties> resolveRuntimeSettings() {
        Optional<GlpiConnectorConfig> saved = repository.findTopByOrderByIdAsc();
        if (saved.isPresent()) {
            GlpiConnectorConfig cfg = saved.get();
            if (!cfg.isEnabled()) {
                return Optional.empty();
            }
            String appToken = hasText(cfg.getAppTokenEncrypted())
                    ? cipherService.decrypt(cfg.getAppTokenEncrypted())
                    : envProperties.appToken();
            String userToken = hasText(cfg.getUserTokenEncrypted())
                    ? cipherService.decrypt(cfg.getUserTokenEncrypted())
                    : envProperties.userToken();
            GlpiProperties props = new GlpiProperties(
                    true,
                    cfg.getBaseUrl(),
                    appToken,
                    userToken,
                    cfg.getPageSize(),
                    cfg.getConnectTimeoutMs(),
                    cfg.getReadTimeoutMs());
            return props.isConfigured() ? Optional.of(props) : Optional.empty();
        }
        if (envProperties.enabled() && envProperties.isConfigured()) {
            return Optional.of(envProperties);
        }
        return Optional.empty();
    }

    private String resolveEncryptedToken(String rawToken, String existingEncrypted) {
        if (hasText(rawToken)) {
            return cipherService.encrypt(rawToken.trim());
        }
        return existingEncrypted;
    }

    private static String normalizeBaseUrl(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}