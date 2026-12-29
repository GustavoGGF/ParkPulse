package com.parkpulse.integration.custom;

/** Configurações específicas do protocolo WebSocket. */
public record WebSocketProtocolConfig(
        String wsUrl,
        String requestMessage,
        String responseMatchField,
        String responseMatchValue) {

    public static WebSocketProtocolConfig empty() {
        return new WebSocketProtocolConfig("", "", "", "");
    }
}
