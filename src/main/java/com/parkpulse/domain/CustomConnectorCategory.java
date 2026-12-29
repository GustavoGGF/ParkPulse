package com.parkpulse.domain;

/** Categorias lógicas disponíveis para organização dos conectores customizados. */
public enum CustomConnectorCategory {
    EDR_ANTIVIRUS("EDR / Antivírus"),
    INVENTORY_ITSM("Inventário / ITSM"),
    MDM("MDM"),
    MONITORING("Monitoramento"),
    REMOTE_ACCESS("Acesso Remoto"),
    OTHER("Outro");

    private final String label;

    CustomConnectorCategory(String label) {
        this.label = label;
    }

    /** Retorna o rótulo amigável da categoria. */
    public String getLabel() {
        return label;
    }
}
