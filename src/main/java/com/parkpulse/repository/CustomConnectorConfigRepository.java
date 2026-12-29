package com.parkpulse.repository;

import com.parkpulse.domain.CustomConnectorConfig;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repositório JPA para configurações de conectores customizados. */
public interface CustomConnectorConfigRepository extends JpaRepository<CustomConnectorConfig, Long> {

    /** Busca um conector customizado pela sua chave única imutável. */
    Optional<CustomConnectorConfig> findBySourceKey(String sourceKey);

    /** Verifica se já existe um conector customizado com a chave informada. */
    boolean existsBySourceKey(String sourceKey);

    /** Verifica se existe ao menos um conector customizado habilitado. */
    boolean existsByEnabledTrue();

    /** Lista todos os conectores customizados habilitados ordenados por nome de exibição. */
    List<CustomConnectorConfig> findByEnabledTrueOrderByDisplayNameAsc();

    /** Lista todos os conectores customizados ordenados por nome de exibição. */
    List<CustomConnectorConfig> findAllByOrderByDisplayNameAsc();
}
