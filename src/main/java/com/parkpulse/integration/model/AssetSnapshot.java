package com.parkpulse.integration.model;

import com.parkpulse.domain.SourceType;
import com.parkpulse.integration.normalization.IdentityNormalizer;
import java.time.Instant;
import java.util.Objects;

/**
 * Contrato canônico imutável publicado pelas rotas Apache Camel em {@code direct:reconcile}.
 *
 * @param sourceType fonte de origem do registro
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

    /** Valida campos obrigatórios e higieniza strings em branco no contrato canônico. */
    public AssetSnapshot {
        Objects.requireNonNull(sourceType, "sourceType must not be null");
        rawHostname = normalizeBlankToNull(rawHostname);
        normalizedHostname = normalizeBlankToNull(normalizedHostname);
        fqdn = normalizeBlankToNull(fqdn);
        serialNumber = normalizeBlankToNull(serialNumber);
        macAddress = normalizeBlankToNull(macAddress);
        operatingSystem = normalizeBlankToNull(operatingSystem);
        sourceStatus = normalizeBlankToNull(sourceStatus);
        rawPayload = (rawPayload == null || rawPayload.isBlank()) ? "{}" : rawPayload.trim();
    }

    /**
     * Cria um {@link AssetSnapshot} aplicando automaticamente a normalização de identidade nos campos brutos.
     *
     * @param sourceType fonte de origem do registro
     * @param rawHostname hostname bruto informado pela fonte
     * @param fqdn FQDN bruto informado pela fonte
     * @param serialNumber número de série bruto
     * @param macAddress endereço MAC bruto
     * @param operatingSystem sistema operacional reportado
     * @param sourceStatus status do ativo na fonte
     * @param lastSeenAt instante do último contato na fonte
     * @param rawPayload payload JSON bruto coletado
     * @return instância imutável com identificadores normalizados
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
        String normalizedFqdn = IdentityNormalizer.normalizeFqdn(fqdn);
        String normalizedHost = IdentityNormalizer.normalizeHostname(rawHostname);
        if (normalizedHost == null) {
            normalizedHost = IdentityNormalizer.normalizeHostname(normalizedFqdn);
        }
        return new AssetSnapshot(
                sourceType,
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