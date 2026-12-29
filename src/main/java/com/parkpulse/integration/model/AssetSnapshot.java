package com.parkpulse.integration.model;

import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.normalization.IdentityNormalizer;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;

/**
 * Contrato canônico imutável publicado pelas rotas Apache Camel em {@code direct:reconcile}.
 *
 * @param sourceKey chave de origem do registro (ex.: {@code AD}, {@code GLPI} ou {@code CROWDSTRIKE})
 * @param rawHostname hostname bruto informado pela fonte
 * @param normalizedHostname hostname normalizado em maiúsculas e sem sufixo de domínio
 * @param fqdn nome de domínio totalmente qualificado normalizado
 * @param serialNumber número de série normalizado
 * @param macAddress endereço MAC normalizado no padrão {@code AA:BB:CC:DD:EE:FF}
 * @param operatingSystem sistema operacional reportado pela fonte
 * @param sourceStatus status do ativo na fonte de origem
 * @param lastSeenAt instante do último contato observado na fonte
 * @param rawPayload payload JSON bruto coletado da fonte
 */
public record AssetSnapshot(
        String sourceKey,
        String rawHostname,
        String normalizedHostname,
        String fqdn,
        String serialNumber,
        String macAddress,
        String operatingSystem,
        String sourceStatus,
        Instant lastSeenAt,
        String rawPayload) {

    /** Construtor de compatibilidade para conectores nativos baseados em {@link SourceType}. */
    public AssetSnapshot(
            SourceType sourceType,
            String rawHostname,
            String normalizedHostname,
            String fqdn,
            String serialNumber,
            String macAddress,
            String operatingSystem,
            String sourceStatus,
            Instant lastSeenAt,
            String rawPayload) {
        this(
                Objects.requireNonNull(sourceType, "sourceType must not be null").name(),
                rawHostname,
                normalizedHostname,
                fqdn,
                serialNumber,
                macAddress,
                operatingSystem,
                sourceStatus,
                lastSeenAt,
                rawPayload);
    }

    /** Valida campos obrigatórios e higieniza strings em branco no contrato canônico. */
    public AssetSnapshot {
        if (sourceKey == null || sourceKey.isBlank()) {
            throw new IllegalArgumentException("sourceKey must not be blank");
        }
        sourceKey = sourceKey.trim().toUpperCase(Locale.ROOT);
        rawHostname = normalizeBlankToNull(rawHostname);
        normalizedHostname = normalizeBlankToNull(normalizedHostname);
        fqdn = normalizeBlankToNull(fqdn);
        serialNumber = normalizeBlankToNull(serialNumber);
        macAddress = normalizeBlankToNull(macAddress);
        operatingSystem = normalizeBlankToNull(operatingSystem);
        sourceStatus = normalizeBlankToNull(sourceStatus);
        rawPayload = (rawPayload == null || rawPayload.isBlank()) ? "{}" : rawPayload.trim();
    }

    /** Retorna o {@link SourceType} nativo correspondente, ou {@code null} para fontes customizadas. */
    public SourceType sourceType() {
        return SourceType.fromKeyOrNull(sourceKey);
    }

    /**
     * Cria um {@link AssetSnapshot} para uma fonte nativa aplicando normalização de identidade.
     */
    public static AssetSnapshot of(
            SourceType sourceType,
            String rawHostname,
            String fqdn,
            String serialNumber,
            String macAddress,
            String operatingSystem,
            String sourceStatus,
            Instant lastSeenAt,
            String rawPayload) {
        Objects.requireNonNull(sourceType, "sourceType must not be null");
        return of(
                sourceType.name(),
                rawHostname,
                fqdn,
                serialNumber,
                macAddress,
                operatingSystem,
                sourceStatus,
                lastSeenAt,
                rawPayload);
    }

    /**
     * Cria um {@link AssetSnapshot} para qualquer chave de fonte aplicando normalização de identidade.
     */
    public static AssetSnapshot of(
            String sourceKey,
            String rawHostname,
            String fqdn,
            String serialNumber,
            String macAddress,
            String operatingSystem,
            String sourceStatus,
            Instant lastSeenAt,
            String rawPayload) {
        String normalizedFqdn = IdentityNormalizer.normalizeFqdn(fqdn);
        String normalizedHost = IdentityNormalizer.normalizeHostname(rawHostname);
        if (normalizedHost == null) {
            normalizedHost = IdentityNormalizer.normalizeHostname(normalizedFqdn);
        }
        return new AssetSnapshot(
                sourceKey,
                rawHostname,
                normalizedHost,
                normalizedFqdn,
                IdentityNormalizer.normalizeSerialNumber(serialNumber),
                IdentityNormalizer.normalizeMacAddress(macAddress),
                operatingSystem,
                sourceStatus,
                lastSeenAt,
                rawPayload);
    }

    private static String normalizeBlankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
