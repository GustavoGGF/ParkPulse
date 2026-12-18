package com.parkpulse.repository;

import com.parkpulse.domain.AdConnectorConfig;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repositório Spring Data JPA para {@link AdConnectorConfig}.
 */
public interface AdConnectorConfigRepository extends JpaRepository<AdConnectorConfig, Long> {

    /** Retorna a configuração única do conector AD, caso já cadastrada. */
    Optional<AdConnectorConfig> findFirstByOrderByIdAsc();
}
