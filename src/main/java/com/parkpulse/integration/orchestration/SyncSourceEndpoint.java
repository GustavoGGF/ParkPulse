package com.parkpulse.integration.orchestration;

import com.parkpulse.domain.SourceType;

/** Contrato de registro para conectores de coleta plug-and-play acionados pelo orquestrador Camel. */
public interface SyncSourceEndpoint {

    /** Retorna o tipo de fonte associado ao conector. */
    SourceType sourceType();

    /** Retorna a URI do endpoint Camel que inicia a coleta da fonte. */
    String endpointUri();

    /** Indica se o conector está habilitado para execução no fan-out. */
    default boolean enabled() {
        return true;
    }
}
