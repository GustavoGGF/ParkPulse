package com.parkpulse.integration.ad;

import java.util.List;

/**
 * Contrato de acesso ao Active Directory via LDAP para teste de conexão e coleta de computadores.
 */
public interface AdLdapClient {

    /** Testa a autenticação (bind) e executa uma consulta leve no Base DN informado. */
    AdConnectionTestResult testConnection(AdConnectionSettings settings);

    /** Coleta todas as entradas de computadores correspondentes ao filtro usando paginação LDAP. */
    List<AdComputerEntry> fetchComputers(AdConnectionSettings settings);
}
