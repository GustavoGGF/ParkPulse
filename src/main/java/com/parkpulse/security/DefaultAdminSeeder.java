package com.parkpulse.security;

import com.parkpulse.domain.AppUser;
import com.parkpulse.domain.UserRole;
import com.parkpulse.repository.AppUserRepository;
import java.time.Instant;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Garante a criação idempotente do usuário administrador padrão na inicialização. */
@Component
public class DefaultAdminSeeder implements ApplicationRunner {

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AdminSeedProperties properties;

    public DefaultAdminSeeder(
            AppUserRepository userRepository,
            PasswordEncoder passwordEncoder,
            AdminSeedProperties properties) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
    }

    /** Cria o usuário admin padrão caso ainda não exista na base. */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userRepository.existsByUsernameIgnoreCase(properties.username())) {
            return;
        }
        String hash = passwordEncoder.encode(properties.initialPassword());
        AppUser admin = new AppUser(
                properties.username(),
                hash,
                UserRole.ADMIN,
                true,
                true,
                Instant.now());
        userRepository.save(admin);
    }
}
