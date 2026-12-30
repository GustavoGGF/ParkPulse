package com.parkpulse.service;

import com.parkpulse.domain.MeshCentralConnectorConfig;
import com.parkpulse.integration.meshcentral.MeshCentralConnectionTestResult;
import com.parkpulse.integration.meshcentral.MeshCentralConnectionTester;
import com.parkpulse.integration.meshcentral.MeshCentralProperties;
import com.parkpulse.integration.meshcentral.MeshCentralWebSocketClient;
import com.parkpulse.repository.MeshCentralConnectorConfigRepository;
import com.parkpulse.security.SecretCipherService;
import com.parkpulse.web.MeshCentralConnectorForm;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serviço de configuração do conector MeshCentral com criptografia de segredos e fallback para env vars. */
@Service
public class MeshCentralConnectorConfigService {

    private final MeshCentralConnectorConfigRepository repository;
    private final SecretCipherService cipherService;
    private final MeshCentralProperties fallbackProperties;
    private final MeshCentralConnectionTester connectionTester;
    private final Clock clock;

    public MeshCentralConnectorConfigService(
            MeshCentralConnectorConfigRepository repository,
            SecretCipherService cipherService,
            MeshCentralProperties fallbackProperties,
            MeshCentralConnectionTester connectionTester,
            Clock clock) {
        this.repository = repository;
        this.cipherService = cipherService;
        this.fallbackProperties = fallbackProperties;
        this.connectionTester = connectionTester;
        this.clock = clock;
    }

    /** Carrega o formulário para a tela administrativa sem expor segredos em texto claro. */
    @Transactional(readOnly = true)
    public MeshCentralConnectorForm getForm() {
        Optional<MeshCentralConnectorConfig> persisted = repository.findTopByOrderByIdAsc();
        MeshCentralConnectorForm form = new MeshCentralConnectorForm();
        if (persisted.isPresent()) {
            MeshCentralConnectorConfig config = persisted.get();
            form.setEnabled(config.isEnabled());
            form.setUrl(config.getUrl());
            form.setUsername(config.getUsername());
            form.setHasAuthToken(isNotBlank(config.getAuthTokenEncrypted()));
            form.setHasPassword(isNotBlank(config.getPasswordEncrypted()));
            form.setConnectTimeoutMs(config.getConnectTimeoutMs());
            form.setReadTimeoutMs(config.getReadTimeoutMs());
            return form;
        }
        form.setEnabled(fallbackProperties.enabled());
        form.setUrl(fallbackProperties.url());
        form.setUsername(fallbackProperties.username());
        form.setHasAuthToken(isNotBlank(fallbackProperties.authToken()));
        form.setHasPassword(isNotBlank(fallbackProperties.password()));
        form.setConnectTimeoutMs(fallbackProperties.connectTimeoutMs());
        form.setReadTimeoutMs(fallbackProperties.readTimeoutMs());
        return form;
    }

    /** Persiste a configuração do MeshCentral criptografando token e senha quando informados. */
    @Transactional
    public void save(MeshCentralConnectorForm form) {
        MeshCentralConnectorConfig config = repository.findTopByOrderByIdAsc()
                .orElseGet(MeshCentralConnectorConfig::new);
        String trimmedUrl = trimToNull(form.getUrl());
        if (trimmedUrl != null) {
            trimmedUrl = MeshCentralWebSocketClient.parseWebSocketUri(trimmedUrl).toString();
        }
        config.setEnabled(form.isEnabled());
        config.setUrl(trimmedUrl);
        config.setUsername(trimToNull(form.getUsername()));
        config.setConnectTimeoutMs(form.getConnectTimeoutMs() > 0 ? form.getConnectTimeoutMs() : 5_000);
        config.setReadTimeoutMs(form.getReadTimeoutMs() > 0 ? form.getReadTimeoutMs() : 15_000);

        if (isNotBlank(form.getAuthToken())) {
            config.setAuthTokenEncrypted(cipherService.encrypt(form.getAuthToken().trim()));
        }
        if (isNotBlank(form.getPassword())) {
            config.setPasswordEncrypted(cipherService.encrypt(form.getPassword().trim()));
        }
        config.setUpdatedAt(Instant.now(clock));
        repository.save(config);
    }

    /** Indica se o conector MeshCentral está habilitado e configurado em runtime. */
    @Transactional(readOnly = true)
    public boolean isEnabled() {
        return resolveRuntimeSettings().isPresent();
    }

    /** Resolve as configurações efetivas de runtime priorizando o banco sobre variáveis de ambiente. */
    @Transactional(readOnly = true)
    public Optional<MeshCentralProperties> resolveRuntimeSettings() {
        Optional<MeshCentralConnectorConfig> persisted = repository.findTopByOrderByIdAsc();
        if (persisted.isPresent()) {
            MeshCentralConnectorConfig config = persisted.get();
            if (!config.isEnabled()) {
                return Optional.empty();
            }
            String sanitizedUrl;
            try {
                sanitizedUrl = MeshCentralWebSocketClient.parseWebSocketUri(config.getUrl()).toString();
            } catch (IllegalArgumentException ex) {
                return Optional.empty();
            }
            MeshCentralProperties props = new MeshCentralProperties(
                    true,
                    sanitizedUrl,
                    decryptOrNull(config.getAuthTokenEncrypted()),
                    config.getUsername(),
                    decryptOrNull(config.getPasswordEncrypted()),
                    config.getConnectTimeoutMs(),
                    config.getReadTimeoutMs());
            return props.isConfigured() ? Optional.of(props) : Optional.empty();
        }
        if (fallbackProperties.enabled() && fallbackProperties.isConfigured()) {
            return Optional.of(fallbackProperties);
        }
        return Optional.empty();
    }

    /** Executa o teste de conectividade usando exclusivamente a configuração salva (ou fallback de env vars). */
    @Transactional(readOnly = true)
    public MeshCentralConnectionTestResult testSavedConnection() {
        MeshCentralProperties props = repository.findTopByOrderByIdAsc()
                .map(config -> new MeshCentralProperties(
                        true,
                        config.getUrl(),
                        decryptOrNull(config.getAuthTokenEncrypted()),
                        config.getUsername(),
                        decryptOrNull(config.getPasswordEncrypted()),
                        config.getConnectTimeoutMs(),
                        config.getReadTimeoutMs()))
                .orElse(fallbackProperties);
        if (props == null || !props.isConfigured()) {
            return MeshCentralConnectionTestResult.failure(
                    "Salve a configuração do MeshCentral antes de testar a conexão.", 0L);
        }
        String sanitizedUrl;
        try {
            sanitizedUrl = MeshCentralWebSocketClient.parseWebSocketUri(props.url()).toString();
        } catch (IllegalArgumentException ex) {
            return MeshCentralConnectionTestResult.failure(
                    "URL do MeshCentral inválida ou não permitida: " + ex.getMessage(), 0L);
        }
        MeshCentralProperties sanitizedProps = new MeshCentralProperties(
                props.enabled(),
                sanitizedUrl,
                props.authToken(),
                props.username(),
                props.password(),
                props.connectTimeoutMs(),
                props.readTimeoutMs());
        return connectionTester.test(sanitizedProps);
    }

    /** Executa o teste de conectividade reaproveitando segredos salvos se o formulário vier em branco. */
    @Transactional(readOnly = true)
    public MeshCentralConnectionTestResult testConnection(MeshCentralConnectorForm form) {
        String authToken = trimToNull(form.getAuthToken());
        String password = trimToNull(form.getPassword());

        Optional<MeshCentralConnectorConfig> persisted = repository.findTopByOrderByIdAsc();
        if (persisted.isPresent()) {
            MeshCentralConnectorConfig config = persisted.get();
            if (authToken == null) {
                authToken = decryptOrNull(config.getAuthTokenEncrypted());
            }
            if (password == null) {
                password = decryptOrNull(config.getPasswordEncrypted());
            }
        } else {
            if (authToken == null) {
                authToken = fallbackProperties.authToken();
            }
            if (password == null) {
                password = fallbackProperties.password();
            }
        }

        String sanitizedUrl;
        try {
            sanitizedUrl = MeshCentralWebSocketClient.parseWebSocketUri(form.getUrl()).toString();
        } catch (IllegalArgumentException ex) {
            return MeshCentralConnectionTestResult.failure(
                    "URL do MeshCentral inválida ou não permitida: " + ex.getMessage(), 0L);
        }

        MeshCentralProperties testProps = new MeshCentralProperties(
                true,
                sanitizedUrl,
                authToken,
                form.getUsername(),
                password,
                Math.max(form.getConnectTimeoutMs(), 500),
                Math.max(form.getReadTimeoutMs(), 500));
        return connectionTester.test(testProps);
    }

    private String decryptOrNull(String encrypted) {
        return isNotBlank(encrypted) ? cipherService.decrypt(encrypted) : null;
    }

    private static boolean isNotBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String trimToNull(String value) {
        return isNotBlank(value) ? value.trim() : null;
    }
}
