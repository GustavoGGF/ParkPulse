package com.parkpulse.service;

import com.parkpulse.domain.CustomConnectorConfig;
import com.parkpulse.integration.custom.CustomConnectorAdapter;
import com.parkpulse.integration.custom.CustomConnectorAdapterRegistry;
import com.parkpulse.integration.custom.CustomConnectorDefinition;
import com.parkpulse.integration.custom.CustomConnectorExecutionService;
import com.parkpulse.integration.custom.RawAssetRecord;
import com.parkpulse.integration.custom.mapping.UniversalAssetSnapshotMapper;
import com.parkpulse.integration.model.AssetSnapshot;
import com.parkpulse.repository.CustomConnectorConfigRepository;
import com.parkpulse.web.CustomConnectorForm;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Serviço responsável por testar conexão e gerar prévia de {@link AssetSnapshot} sem salvar o conector. */
@Service
public class CustomConnectorTestService {

    private static final int SAMPLE_LIMIT = 5;
    private static final int MAX_PREVIEW_CHARS = 2500;

    private final CustomConnectorConfigRepository configRepository;
    private final CustomConnectorFormMapper formMapper;
    private final CustomConnectorExecutionService executionService;
    private final CustomConnectorAdapterRegistry adapterRegistry;
    private final UniversalAssetSnapshotMapper snapshotMapper;

    public CustomConnectorTestService(
            CustomConnectorConfigRepository configRepository,
            CustomConnectorFormMapper formMapper,
            CustomConnectorExecutionService executionService,
            CustomConnectorAdapterRegistry adapterRegistry,
            UniversalAssetSnapshotMapper snapshotMapper) {
        this.configRepository = configRepository;
        this.formMapper = formMapper;
        this.executionService = executionService;
        this.adapterRegistry = adapterRegistry;
        this.snapshotMapper = snapshotMapper;
    }

    /** Executa teste de conexão e coleta até 5 registros de amostra com mapeamento para {@link AssetSnapshot}. */
    public CustomConnectorTestResult test(CustomConnectorForm form) {
        long startNanos = System.nanoTime();
        try {
            Map<String, String> existingSecrets = Map.of();
            if (form.getId() != null) {
                Optional<CustomConnectorConfig> saved = configRepository.findById(form.getId());
                if (saved.isPresent()) {
                    existingSecrets = executionService.decryptSecrets(saved.get().getEncryptedSecrets());
                }
            }
            Map<String, String> mergedSecrets = formMapper.mergeSecrets(form, existingSecrets);
            CustomConnectorDefinition definition = formMapper.toDefinition(form, mergedSecrets);
            CustomConnectorAdapter adapter = adapterRegistry.getAdapter(definition.protocol());

            List<RawAssetRecord> rawRecords = adapter.fetchRecords(definition, SAMPLE_LIMIT);
            List<AssetSnapshot> snapshots = new ArrayList<>();
            for (RawAssetRecord raw : rawRecords) {
                snapshotMapper.map(definition.sourceKey(), raw, definition.mappingConfig())
                        .ifPresent(snapshots::add);
            }
            long latencyMs = Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L);
            String preview = rawRecords.isEmpty() ? null : truncate(rawRecords.get(0).rawJson());
            String message = rawRecords.isEmpty()
                    ? "Conexão bem-sucedida, mas nenhum registro foi encontrado no caminho configurado."
                    : String.format("Conexão bem-sucedida: %d registro(s) amostrado(s) e %d mapeado(s) em %d ms.",
                            rawRecords.size(), snapshots.size(), latencyMs);
            return new CustomConnectorTestResult(true, message, latencyMs, rawRecords.size(), snapshots, preview);
        } catch (Exception ex) {
            long latencyMs = Math.max(1L, (System.nanoTime() - startNanos) / 1_000_000L);
            String msg = ex.getMessage() != null && !ex.getMessage().isBlank()
                    ? ex.getMessage()
                    : ex.getClass().getSimpleName();
            return CustomConnectorTestResult.failure("Falha na conexão: " + msg, latencyMs);
        }
    }

    private static String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() > MAX_PREVIEW_CHARS
                ? value.substring(0, MAX_PREVIEW_CHARS) + "\n..."
                : value;
    }
}
