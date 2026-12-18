package com.parkpulse.repository;

import com.parkpulse.domain.MeshCentralConnectorConfig;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repositório JPA para persistência da configuração do conector MeshCentral. */
public interface MeshCentralConnectorConfigRepository extends JpaRepository<MeshCentralConnectorConfig, Long> {

    /** Retorna a primeira (e única) configuração persistida do MeshCentral, se existir. */
    Optional<MeshCentralConnectorConfig> findTopByOrderByIdAsc();
}
