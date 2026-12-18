package com.parkpulse.integration.glpi;

/**
 * Versão da REST API do GLPI utilizada pelo conector.
 */
public enum GlpiApiVersion {
    /** API legada ({@code apirest.php}) com {@code App-Token} e {@code User-Token}. */
    V1,
    /** API moderna ({@code api.php/v2.x}) com autenticação OAuth2. */
    V2
}