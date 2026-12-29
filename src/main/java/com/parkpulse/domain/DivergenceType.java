package com.parkpulse.domain;

/** Tipos de divergência detectados pela matriz de reconciliação entre fontes. */
public enum DivergenceType {
    /** Máquina ativa no AD sem cadastro no GLPI. */
    IN_AD_MISSING_GLPI,
    /** Registro presente no DNS sem máquina correspondente no AD. */
    IN_DNS_MISSING_AD,
    /** Máquina presente no GLPI sem correspondência no AD. */
    IN_GLPI_MISSING_AD,
    /** Dispositivo presente no MeshCentral sem correspondência no AD. */
    IN_MESHCENTRAL_MISSING_AD,
    /** Máquina presente no AD ou GLPI sem agente MeshCentral. */
    MISSING_MESHCENTRAL_AGENT,
    /** Máquina ativa em outra fonte (AD, GLPI ou MeshCentral) sem registro DNS efetivo. */
    MISSING_DNS,
    /** Máquina desativada no AD, mas ainda ativa no GLPI ou MeshCentral. */
    DISABLED_IN_AD_ACTIVE_IN_OTHER,
    /** Computadores diferentes compartilhando o mesmo endereço IP no DNS. */
    DNS_DUPLICATE_IP,
    /** Registro DNS inalterado há mais de 90 dias (limiar configurável). */
    DNS_STALE,
    /** Máquina ativa no AD ausente em um conector customizado que exige presença. */
    MISSING_IN_CUSTOM_CONNECTOR,
    /** Máquina presente em um conector customizado sem correspondência no AD. */
    IN_CUSTOM_CONNECTOR_MISSING_AD,
    /** Máquina desativada no AD, mas ainda ativa em um conector customizado. */
    DISABLED_IN_AD_ACTIVE_IN_CUSTOM_CONNECTOR
}
