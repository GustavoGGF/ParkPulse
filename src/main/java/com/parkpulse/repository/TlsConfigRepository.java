package com.parkpulse.repository;

import com.parkpulse.domain.TlsConfig;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repositório JPA para a configuração singleton de SSL/TLS da aplicação. */
public interface TlsConfigRepository extends JpaRepository<TlsConfig, Long> {
}
