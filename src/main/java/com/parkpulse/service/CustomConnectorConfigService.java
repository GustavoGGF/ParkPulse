package com.parkpulse.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.parkpulse.domain.CustomConnectorConfig;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.custom.CustomConnectorExecutionService;
import com.parkpulse.repository.CustomConnectorConfigRepository;
import com.parkpulse.repository.SourceRecordRepository;
import com.parkpulse.security.SecretCipherService;
import com.parkpulse.web.CustomConnectorForm;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serviço de gerenciamento CRUD de conectores customizados com criptografia de segredos. */
@Service
public class CustomConnectorConfigService {

    private final CustomConnectorConfigRepository configRepository;
    private final SourceRecordRepository sourceRecordRepository;
    private final ReconciliationService reconciliationService;
    private final CustomConnectorFormMapper formMapper;
    private final CustomConnectorExecutionService executionService;
    private final SecretCipherService secretCipherService;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public CustomConnectorConfigService(
            CustomConnectorConfigRepository configRepository,
            SourceRecordRepository sourceRecordRepository,
            ReconciliationService reconciliationService,
            CustomConnectorFormMapper formMapper,
            CustomConnectorExecutionService executionService,
            SecretCipherService secretCipherService,
            ObjectMapper objectMapper,
            Clock clock) {
        this.configRepository = configRepository;
        this.sourceRecordRepository = sourceRecordRepository;
        this.reconciliationService = reconciliationService;
        this.formMapper = formMapper;
        this.executionService = executionService;
        this.secretCipherService = secretCipherService;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    /** Lista todos os conectores customizados ordenados por nome. */
    @Transactional(readOnly = true)
    public List<CustomConnectorConfig> findAll() {
        return configRepository.findAllByOrderByDisplayNameAsc();
    }

    /** Lista todos os conectores customizados habilitados. */
    @Transactional(readOnly = true)
    public List<CustomConnectorConfig> findEnabled() {
        return configRepository.findByEnabledTrueOrderByDisplayNameAsc();
    }

    /** Busca um conector customizado por ID. */
    @Transactional(readOnly = true)
    public Optional<CustomConnectorConfig> findById(Long id) {
        return configRepository.findById(id);
    }

    /** Monta o formulário de edição para um conector existente (sem expor segredos). */
    @Transactional(readOnly = true)
    public Optional<CustomConnectorForm> findFormById(Long id) {
        return configRepository.findById(id).map(formMapper::toForm);
    }

    /** Cria um novo conector customizado validando unicidade e reserva de {@code sourceKey}. */
    @Transactional
    public CustomConnectorConfig create(CustomConnectorForm form) {
        String sourceKey = normalizeAndValidateKey(form.getSourceKey());
        if (SourceType.isReservedKey(sourceKey)) {
            throw new IllegalArgumentException("A chave '" + sourceKey + "' é reservada para conectores nativos.");
        }
        if (configRepository.existsBySourceKey(sourceKey)) {
            throw new IllegalArgumentException("Já existe um conector customizado com a chave '" + sourceKey + "'.");
        }
        CustomConnectorConfig entity = new CustomConnectorConfig(sourceKey, clock.instant());
        applyForm(entity, form, Map.of());
        return configRepository.save(entity);
    }

    /** Atualiza um conector existente preservando segredos quando deixados em branco. */
    @Transactional
    public CustomConnectorConfig update(Long id, CustomConnectorForm form) {
        CustomConnectorConfig entity = configRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Conector customizado não encontrado: " + id));
        Map<String, String> existingSecrets = executionService.decryptSecrets(entity.getEncryptedSecrets());
        applyForm(entity, form, existingSecrets);
        return configRepository.save(entity);
    }

    /** Alterna o estado habilitado/desabilitado de um conector customizado. */
    @Transactional
    public CustomConnectorConfig toggleEnabled(Long id) {
        CustomConnectorConfig entity = configRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Conector customizado não encontrado: " + id));
        entity.setEnabled(!entity.isEnabled(), clock.instant());
        return configRepository.save(entity);
    }

    /** Remove o conector, apaga seus {@code SourceRecord}s e limpa eventuais máquinas órfãs. */
    @Transactional
    public void delete(Long id) {
        CustomConnectorConfig entity = configRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Conector customizado não encontrado: " + id));
        String sourceKey = entity.getSourceKey();
        sourceRecordRepository.deleteBySourceKey(sourceKey);
        configRepository.delete(entity);
        reconciliationService.cleanupOrphanMachines();
    }

    /** Indica se o conector possui segredos salvos no banco (sem expô-los). */
    @Transactional(readOnly = true)
    public boolean hasSavedSecrets(Long id) {
        if (id == null) {
            return false;
        }
        return configRepository.findById(id)
                .map(cfg -> cfg.getEncryptedSecrets() != null && !cfg.getEncryptedSecrets().isBlank())
                .orElse(false);
    }

    private void applyForm(
            CustomConnectorConfig entity, CustomConnectorForm form, Map<String, String> existingSecrets) {
        Map<String, String> mergedSecrets = formMapper.mergeSecrets(form, existingSecrets);
        String encryptedSecrets = encryptSecrets(mergedSecrets);

        entity.updateSettings(
                form.getDisplayName().trim(),
                form.getCategory(),
                trimToNull(form.getDescription()),
                form.isEnabled(),
                form.getProtocol(),
                form.getAuthType(),
                trimToNull(form.getExternalUrlTemplate()),
                form.getConnectTimeoutMs(),
                form.getReadTimeoutMs(),
                form.isTrustAllCerts(),
                formMapper.serializeProtocolConfig(form),
                formMapper.serializeAuthConfig(form),
                formMapper.serializeMappingConfig(form),
                encryptedSecrets,
                form.isAlertWhenMissingInConnector(),
                form.isAlertWhenMissingInAd(),
                form.isAlertWhenDisabledInAdActiveHere(),
                form.isCreateMachineIfNotFound(),
                form.isContributeToInactivity(),
                form.isPruneStaleRecords(),
                clock.instant());
    }

    private String encryptSecrets(Map<String, String> secrets) {
        if (secrets == null || secrets.isEmpty()) {
            return null;
        }
        try {
            String json = objectMapper.writeValueAsString(secrets);
            return secretCipherService.encrypt(json);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to encrypt custom connector secrets", ex);
        }
    }

    private static String normalizeAndValidateKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new IllegalArgumentException("sourceKey must not be blank");
        }
        return rawKey.trim().toUpperCase(Locale.ROOT);
    }

    private static String trimToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
