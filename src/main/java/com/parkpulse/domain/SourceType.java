package com.parkpulse.domain;

import java.util.Locale;

/** Fontes externas de inventário suportadas nativamente pelo ParkPulse. */
public enum SourceType {
    AD,
    DNS,
    GLPI,
    MESHCENTRAL,
    ANTIVIRUS;

    /** Converte uma chave de fonte em {@link SourceType} nativo ou retorna {@code null} para fontes customizadas. */
    public static SourceType fromKeyOrNull(String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        String normalized = key.trim().toUpperCase(Locale.ROOT);
        for (SourceType type : values()) {
            if (type.name().equals(normalized)) {
                return type;
            }
        }
        return null;
    }

    /** Indica se a chave pertence às fontes nativas reservadas do sistema. */
    public static boolean isReservedKey(String key) {
        return fromKeyOrNull(key) != null;
    }
}
