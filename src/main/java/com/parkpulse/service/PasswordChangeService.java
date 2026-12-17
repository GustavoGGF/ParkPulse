package com.parkpulse.service;

import com.parkpulse.domain.AppUser;
import com.parkpulse.repository.AppUserRepository;
import java.time.Instant;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serviço de negócio responsável pela validação e alteração de senha do usuário. */
@Service
public class PasswordChangeService {

    private static final int MIN_PASSWORD_LENGTH = 8;

    private final AppUserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public PasswordChangeService(
            AppUserRepository userRepository,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    /** Valida regras de segurança e atualiza a senha do usuário autenticado. */
    @Transactional
    public AppUser changePassword(
            String username,
            String currentPassword,
            String newPassword,
            String confirmPassword) {
        AppUser user = userRepository.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new PasswordChangeException("Usuário não encontrado."));

        if (currentPassword == null || !passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new PasswordChangeException("A senha atual informada está incorreta.");
        }
        if (newPassword == null || newPassword.length() < MIN_PASSWORD_LENGTH) {
            throw new PasswordChangeException("A nova senha deve ter pelo menos 8 caracteres.");
        }
        if (!newPassword.equals(confirmPassword)) {
            throw new PasswordChangeException("A confirmação da nova senha não confere.");
        }
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new PasswordChangeException("A nova senha deve ser diferente da senha atual.");
        }

        user.updatePassword(passwordEncoder.encode(newPassword), Instant.now());
        return userRepository.save(user);
    }
}
