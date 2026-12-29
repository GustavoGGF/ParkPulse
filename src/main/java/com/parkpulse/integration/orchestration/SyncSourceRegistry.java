package com.parkpulse.integration.orchestration;

import com.parkpulse.domain.CustomConnectorConfig;
import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.config.SyncOrchestrationProperties;
import com.parkpulse.integration.custom.CustomConnectorSyncRoute;
import com.parkpulse.repository.CustomConnectorConfigRepository;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** Registro central de endpoints de conectores ativos (nativos e customizados) para o fan-out paralelo do Camel. */
@Component
public class SyncSourceRegistry {

    private final List<SyncSourceEndpoint> endpoints;
    private final SyncOrchestrationProperties properties;
    private final CustomConnectorConfigRepository customConnectorConfigRepository;

    public SyncSourceRegistry(List<SyncSourceEndpoint> endpoints, SyncOrchestrationProperties properties) {
        this(endpoints, properties, null);
    }

    @Autowired
    public SyncSourceRegistry(
            List<SyncSourceEndpoint> endpoints,
            SyncOrchestrationProperties properties,
            CustomConnectorConfigRepository customConnectorConfigRepository) {
        this.endpoints = endpoints != null ? List.copyOf(endpoints) : List.of();
        this.properties = properties;
        this.customConnectorConfigRepository = customConnectorConfigRepository;
    }

    /** Resolve a lista de URIs ativas (sem duplicatas), priorizando o conector principal (AD) antes dos secundários. */
    public List<String> resolveActiveEndpoints() {
        Set<String> activeUris = new LinkedHashSet<>();
        activeUris.addAll(resolvePrimaryEndpoints());
        activeUris.addAll(resolveSecondaryEndpoints());
        return List.copyOf(activeUris);
    }

    /** Resolve os tipos de fonte nativos ativos (sem duplicatas), priorizando AD. */
    public List<SourceType> resolveActiveSourceTypes() {
        Set<SourceType> activeSources = new LinkedHashSet<>();
        for (SyncSourceEndpoint endpoint : endpoints) {
            if (isValidEnabledEndpoint(endpoint) && endpoint.sourceType() == SourceType.AD) {
                activeSources.add(SourceType.AD);
            }
        }
        for (SyncSourceEndpoint endpoint : endpoints) {
            if (isValidEnabledEndpoint(endpoint) && endpoint.sourceType() != null && endpoint.sourceType() != SourceType.AD) {
                activeSources.add(endpoint.sourceType());
            }
        }
        return List.copyOf(activeSources);
    }

    /** Resolve todas as chaves de fonte ativas (nativas e customizadas), priorizando AD. */
    public List<String> resolveActiveSourceKeys() {
        Set<String> keys = new LinkedHashSet<>();
        for (SourceType nativeType : resolveActiveSourceTypes()) {
            keys.add(nativeType.name());
        }
        if (customConnectorConfigRepository != null) {
            for (CustomConnectorConfig config : customConnectorConfigRepository.findByEnabledTrueOrderByDisplayNameAsc()) {
                keys.add(config.getSourceKey());
            }
        }
        return List.copyOf(keys);
    }

    /** Resolve as URIs ativas do conector principal ({@link SourceType#AD}). */
    public List<String> resolvePrimaryEndpoints() {
        Set<String> primaryUris = new LinkedHashSet<>();
        for (SyncSourceEndpoint endpoint : endpoints) {
            if (isValidEnabledEndpoint(endpoint) && endpoint.sourceType() == SourceType.AD) {
                primaryUris.add(endpoint.endpointUri().trim());
            }
        }
        return List.copyOf(primaryUris);
    }

    /** Resolve as URIs ativas dos conectores secundários (não-AD), customizados e endpoints extras configurados. */
    public List<String> resolveSecondaryEndpoints() {
        Set<String> secondaryUris = new LinkedHashSet<>();
        for (SyncSourceEndpoint endpoint : endpoints) {
            if (isValidEnabledEndpoint(endpoint) && endpoint.sourceType() != SourceType.AD) {
                secondaryUris.add(endpoint.endpointUri().trim());
            }
        }
        if (customConnectorConfigRepository != null && customConnectorConfigRepository.existsByEnabledTrue()) {
            secondaryUris.add(CustomConnectorSyncRoute.DIRECT_SYNC_CUSTOM_ALL);
        }
        if (properties != null && properties.extraSourceEndpoints() != null) {
            secondaryUris.addAll(properties.extraSourceEndpoints());
        }
        return List.copyOf(secondaryUris);
    }

    private boolean isValidEnabledEndpoint(SyncSourceEndpoint endpoint) {
        return endpoint != null
                && endpoint.enabled()
                && endpoint.endpointUri() != null
                && !endpoint.endpointUri().trim().isEmpty();
    }

    /** Tenta identificar o {@link SourceType} correspondente a uma URI de endpoint registrada. */
    public Optional<SourceType> resolveSourceType(String endpointUri) {
        if (endpointUri == null || endpointUri.isBlank()) {
            return Optional.empty();
        }
        String normalized = endpointUri.trim();
        return endpoints.stream()
                .filter(endpoint -> endpoint != null && endpoint.endpointUri() != null)
                .filter(endpoint -> normalized.equals(endpoint.endpointUri().trim()))
                .map(SyncSourceEndpoint::sourceType)
                .findFirst();
    }
}
