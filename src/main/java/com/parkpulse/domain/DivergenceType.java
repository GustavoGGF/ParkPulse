package com.parkpulse.domain;

/** Tipos de divergência detectados pela matriz de reconciliação entre fontes. */
public enum DivergenceType {
    /** Máquina ativa no AD sem cadastro no GLPI. */
    IN_AD_MISSING_GLPI,
    /** Registro presente no DNS sem máquina correspondente no AD. */
    IN_DNS_MISSING_AD,
    /** Máquina presente no AD ou GLPI sem agente MeshCentral. */
    MISSING_MESHCENTRAL_AGENT,
    /** Máquina desativada no AD, mas ainda ativa no GLPI ou MeshCentral. */
    DISABLED_IN_AD_ACTIVE_IN_OTHER,
    /** Computadores diferentes compartilhando o mesmo endereço IP no DNS. */
    DNS_DUPLICATE_IP,
    /** Registro DNS inalterado há mais de 90 dias (limiar configurável). */
    DNS_STALE
}
