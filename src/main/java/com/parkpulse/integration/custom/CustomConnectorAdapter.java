package com.parkpulse.integration.custom;

import com.parkpulse.domain.CustomConnectorProtocol;
import java.util.List;

/** Contrato SPI para adapters de coleta de conectores customizados por protocolo. */
public interface CustomConnectorAdapter {

    /** Retorna o protocolo atendido por este adapter. */
    CustomConnectorProtocol protocol();

    /**
     * Executa a coleta de registros brutos da fonte externa.
     *
     * @param definition definição completa do conector com segredos descriptografados
     * @param maxItemsOverride limite opcional de itens (usado no modo de teste/pré-visualização); {@code <= 0} desativa o limite
     * @return lista de registros brutos coletados
     */
    List<RawAssetRecord> fetchRecords(CustomConnectorDefinition definition, int maxItemsOverride);
}
