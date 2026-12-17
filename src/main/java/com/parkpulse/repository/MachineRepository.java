package com.parkpulse.repository;

import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repositório JPA para consulta e persistência de máquinas canônicas. */
public interface MachineRepository extends JpaRepository<Machine, Long> {

    /** Busca máquina pela chave canônica ignorando maiúsculas e minúsculas. */
    Optional<Machine> findByCanonicalKeyIgnoreCase(String canonicalKey);

    /** Busca máquina pelo hostname normalizado ignorando maiúsculas e minúsculas. */
    Optional<Machine> findByHostnameIgnoreCase(String hostname);

    /** Busca máquina pelo FQDN ignorando maiúsculas e minúsculas. */
    Optional<Machine> findByFqdnIgnoreCase(String fqdn);

    /** Busca máquina pelo número de série ignorando maiúsculas e minúsculas. */
    Optional<Machine> findBySerialNumberIgnoreCase(String serialNumber);

    /** Busca máquina pelo endereço MAC ignorando maiúsculas e minúsculas. */
    Optional<Machine> findByMacAddressIgnoreCase(String macAddress);

    /** Lista máquinas filtradas pela faixa de inatividade consolidada. */
    List<Machine> findByInactivityBand(InactivityBand inactivityBand);

    /** Conta máquinas por faixa de inatividade consolidada. */
    long countByInactivityBand(InactivityBand inactivityBand);
}
