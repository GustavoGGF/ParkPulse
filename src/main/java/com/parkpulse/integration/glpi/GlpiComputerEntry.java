package com.parkpulse.integration.glpi;

/**
 * Representa um computador coletado da REST API ({@code /Computer}) do GLPI.
 */
public record GlpiComputerEntry(
        Long id,
        String name,
        String serial,
        boolean deleted,
        String lastInventoryUpdate,
        String dateMod,
        String rawJson) {
}