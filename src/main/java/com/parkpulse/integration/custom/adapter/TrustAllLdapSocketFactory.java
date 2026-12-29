package com.parkpulse.integration.custom.adapter;

import javax.net.SocketFactory;

/**
 * {@link SocketFactory} JNDI para conexões {@code ldaps://} com certificados autoassinados
 * quando {@code trustAllCerts} estiver habilitado na configuração do conector customizado.
 */
public final class TrustAllLdapSocketFactory {

    private TrustAllLdapSocketFactory() {
    }

    /** Retorna a fábrica de sockets SSL que confia em certificados autoassinados. */
    public static SocketFactory getDefault() {
        return CustomTlsHelper.createTrustAllSslContext().getSocketFactory();
    }
}
