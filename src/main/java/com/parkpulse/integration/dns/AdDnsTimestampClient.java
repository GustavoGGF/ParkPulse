package com.parkpulse.integration.dns;

import java.time.Instant;
import java.util.Optional;

/**
 * Contrato para consulta do atributo {@code createTimeStamp} de um nó DNS no Active Directory.
 */
public interface AdDnsTimestampClient {

    /**
     * Busca o {@code createTimeStamp} do registro DNS associado ao hostname/FQDN informado.
     *
     * @param hostname hostname curto da máquina
     * @param fqdn FQDN da máquina (pode ser {@code null})
     * @return {@link Instant} correspondente quando encontrado, ou {@link Optional#empty()}
     */
    Optional<Instant> fetchCreateTimestamp(String hostname, String fqdn);
}
