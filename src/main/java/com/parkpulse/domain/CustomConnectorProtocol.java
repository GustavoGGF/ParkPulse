package com.parkpulse.domain;

/** Protocolos de coleta suportados pelos conectores customizados do ParkPulse. */
public enum CustomConnectorProtocol {
    REST("REST / HTTP(S) JSON"),
    LDAP("LDAP Genérico"),
    SQL("SQL Somente Leitura"),
    WEBSOCKET("WebSocket");

    private final String label;

    CustomConnectorProtocol(String label) {
        this.label = label;
    }

    /** Retorna o rótulo amigável para exibição na interface. */
    public String getLabel() {
        return label;
    }
}
