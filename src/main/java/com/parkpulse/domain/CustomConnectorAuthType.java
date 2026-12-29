package com.parkpulse.domain;

/** Modos de autenticação suportados pelos conectores customizados. */
public enum CustomConnectorAuthType {
    NONE("Nenhuma"),
    BASIC("HTTP Basic (Usuário / Senha)"),
    BEARER_TOKEN("Bearer Token"),
    API_KEY("API Key (Header / Query Param)"),
    OAUTH2_CLIENT_CREDENTIALS("OAuth2 Client Credentials"),
    OAUTH2_PASSWORD("OAuth2 Password"),
    SESSION_LOGIN("Login de Sessão (Token em 2 etapas)"),
    SIMPLE_BIND("LDAP Simple Bind"),
    WS_AUTH_MESSAGE("Mensagem JSON de Autenticação (WebSocket)");

    private final String label;

    CustomConnectorAuthType(String label) {
        this.label = label;
    }

    /** Retorna o rótulo amigável do modo de autenticação. */
    public String getLabel() {
        return label;
    }
}
