package com.parkpulse.integration.orchestration;

import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.config.SyncOrchestrationProperties;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Registro central de endpoints de conectores ativos para o fan-out paralelo do Camel. */
@Component
public class SyncSourceRegistry {

    private final List<SyncSourceEndpoint> endpoints;
    private final SyncOrchestrationProperties properties;

    public SyncSourceRegistry(List<SyncSourceEndpoint> endpoints, SyncOrchestrationProperties properties) {
        this.endpoints = endpoints != null ? List.copyOf(endpoints) : List.of();
        this.properties = properties;
    }

    /** Resolve a lista de URIs ativas (sem duplicatas) para disparo via {@code recipientList}. */
    public List<String> resolveActiveEndpoints() {
        Set<String> activeUris = new LinkedHashSet<>();
        for (SyncSourceEndpoint endpoint : endpoints) {
            if (endpoint != null && endpoint.enabled() && endpoint.endpointUri() != null) {
                String trimmed = endpoint.endpointUri().trim();
                if (!trimmed.isEmpty()) {
                    activeUris.add(trimmed);
                }
            }
        }
        if (properties != null && properties.extraSourceEndpoints() != null) {
            activeUris.addAll(properties.extraSourceEndpoints());
        }
        return List.copyOf(activeUris);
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
