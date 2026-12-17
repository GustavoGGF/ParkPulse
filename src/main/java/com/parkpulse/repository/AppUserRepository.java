package com.parkpulse.repository;

import com.parkpulse.domain.AppUser;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Repositório JPA para consulta e persistência de usuários. */
public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    /** Busca usuário pelo nome ignorando maiúsculas e minúsculas. */
    Optional<AppUser> findByUsernameIgnoreCase(String username);

    /** Verifica se já existe usuário cadastrado com o nome informado. */
    boolean existsByUsernameIgnoreCase(String username);
}
