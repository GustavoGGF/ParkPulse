package com.parkpulse.repository;

import com.parkpulse.domain.DnsConnectorConfig;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repositório JPA para configuração do conector DNS. */
public interface DnsConnectorConfigRepository extends JpaRepository<DnsConnectorConfig, Long> {

    /** Retorna a configuração única do conector DNS, se existir. */
    Optional<DnsConnectorConfig> findTopByOrderByIdAsc();
}
