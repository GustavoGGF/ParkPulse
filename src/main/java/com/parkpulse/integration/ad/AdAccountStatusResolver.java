package com.parkpulse.integration.ad;

/**
 * Decodificador do bitmask {@code userAccountControl} do Active Directory para status canônico.
 */
public final class AdAccountStatusResolver {

    private static final int ACCOUNT_DISABLE_FLAG = 0x0002;

    private AdAccountStatusResolver() {
    }

    /**
     * Resolve o status da conta de computador no AD a partir do atributo {@code userAccountControl}.
     *
     * @param rawUserAccountControl valor inteiro do bitmask em formato texto
     * @return {@code DISABLED}, {@code ACTIVE} ou {@code UNKNOWN}
     */
    public static String resolve(String rawUserAccountControl) {
        if (rawUserAccountControl == null || rawUserAccountControl.isBlank()) {
            return "UNKNOWN";
        }
        try {
            int uac = Integer.parseInt(rawUserAccountControl.trim());
            return (uac & ACCOUNT_DISABLE_FLAG) != 0 ? "DISABLED" : "ACTIVE";
        } catch (NumberFormatException ex) {
            return "UNKNOWN";
        }
    }
}
