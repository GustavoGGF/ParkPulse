package com.parkpulse.service;

import com.parkpulse.domain.GlpiConnectorConfig;
import com.parkpulse.integration.glpi.GlpiApiVersion;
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
            form.setApiVersion(cfg.getApiVersion());
            form.setBaseUrl(cfg.getBaseUrl());
            form.setOauthClientId(cfg.getOauthClientId());
            form.setOauthUsername(cfg.getOauthUsername());
            form.setOauthScope(hasText(cfg.getOauthScope()) ? cfg.getOauthScope() : "api");
            form.setPageSize(cfg.getPageSize());
            form.setConnectTimeoutMs(cfg.getConnectTimeoutMs());
            form.setReadTimeoutMs(cfg.getReadTimeoutMs());
            return form;
        }
        form.setEnabled(envProperties.enabled());
        form.setApiVersion(envProperties.apiVersion());
        form.setBaseUrl(envProperties.baseUrl());
        form.setOauthClientId(envProperties.oauthClientId());
        form.setOauthUsername(envProperties.oauthUsername());
        form.setOauthScope(envProperties.oauthScope());
        form.setPageSize(envProperties.pageSize());
        form.setConnectTimeoutMs(envProperties.connectTimeoutMs());
        form.setReadTimeoutMs(envProperties.readTimeoutMs());
        return form;
    }

    /** Indica se já existem tokens v1 criptografados salvos no banco de dados. */
    @Transactional(readOnly = true)
    public boolean hasSavedTokens() {
        return repository.findTopByOrderByIdAsc()
                .map(cfg -> hasText(cfg.getAppTokenEncrypted()) && hasText(cfg.getUserTokenEncrypted()))
                .orElse(false);
    }

    /** Indica se já existe client_secret OAuth2 salvo no banco de dados. */
    @Transactional(readOnly = true)
    public boolean hasSavedOauthSecrets() {
        return repository.findTopByOrderByIdAsc()
                .map(cfg -> hasText(cfg.getOauthClientSecretEncrypted()))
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
        String encryptedClientSecret = resolveEncryptedToken(
                form.getOauthClientSecret(),
                existing.map(GlpiConnectorConfig::getOauthClientSecretEncrypted).orElse(null));
        String encryptedOauthPassword = resolveEncryptedToken(
                form.getOauthPassword(),
                existing.map(GlpiConnectorConfig::getOauthPasswordEncrypted).orElse(null));

        GlpiApiVersion version = form.getApiVersion() == null ? GlpiApiVersion.V1 : form.getApiVersion();
        String normalizedUrl = normalizeBaseUrl(form.getBaseUrl());
        String scope = hasText(form.getOauthScope()) ? form.getOauthScope().trim() : "api";
        if (existing.isPresent()) {
            existing.get().update(
                    form.isEnabled(),
                    version,
                    normalizedUrl,
                    encryptedAppToken,
                    encryptedUserToken,
                    trimToNull(form.getOauthClientId()),
                    encryptedClientSecret,
                    trimToNull(form.getOauthUsername()),
                    encryptedOauthPassword,
                    scope,
                    form.getPageSize(),
                    form.getConnectTimeoutMs(),
                    form.getReadTimeoutMs(),
                    clock.instant());
            repository.save(existing.get());
            return;
        }
        repository.save(new GlpiConnectorConfig(
                form.isEnabled(),
                version,
                normalizedUrl,
                encryptedAppToken,
                encryptedUserToken,
                trimToNull(form.getOauthClientId()),
                encryptedClientSecret,
                trimToNull(form.getOauthUsername()),
                encryptedOauthPassword,
                scope,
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
            String clientSecret = hasText(cfg.getOauthClientSecretEncrypted())
                    ? cipherService.decrypt(cfg.getOauthClientSecretEncrypted())
                    : envProperties.oauthClientSecret();
            String oauthPassword = hasText(cfg.getOauthPasswordEncrypted())
                    ? cipherService.decrypt(cfg.getOauthPasswordEncrypted())
                    : envProperties.oauthPassword();
            GlpiProperties props = new GlpiProperties(
                    true,
                    cfg.getApiVersion(),
                    cfg.getBaseUrl(),
                    appToken,
                    userToken,
                    hasText(cfg.getOauthClientId()) ? cfg.getOauthClientId() : envProperties.oauthClientId(),
                    clientSecret,
                    hasText(cfg.getOauthUsername()) ? cfg.getOauthUsername() : envProperties.oauthUsername(),
                    oauthPassword,
                    hasText(cfg.getOauthScope()) ? cfg.getOauthScope() : envProperties.oauthScope(),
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

    private static String trimToNull(String value) {
        return hasText(value) ? value.trim() : null;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}