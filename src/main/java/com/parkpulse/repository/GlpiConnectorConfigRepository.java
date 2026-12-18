package com.parkpulse.repository;

import com.parkpulse.domain.GlpiConnectorConfig;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repositório JPA para configuração persistida do conector GLPI. */
public interface GlpiConnectorConfigRepository extends JpaRepository<GlpiConnectorConfig, Long> {

    /** Retorna o registro de configuração mais recente do GLPI, se existir. */
    Optional<GlpiConnectorConfig> findTopByOrderByIdAsc();
}