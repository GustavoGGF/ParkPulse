package com.parkpulse.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.parkpulse.domain.AppUser;
import com.parkpulse.domain.UserRole;
import com.parkpulse.repository.AppUserRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class PasswordChangeServiceTest {

    @Mock
    private AppUserRepository userRepository;

    private PasswordEncoder passwordEncoder;
    private PasswordChangeService service;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        service = new PasswordChangeService(userRepository, passwordEncoder);
    }

    @Test
    void updatesPasswordAndClearsMustChangeFlag() {
        AppUser user = new AppUser(
                "admin",
                passwordEncoder.encode("admin"),
                UserRole.ADMIN,
                true,
                true,
                Instant.now());
        when(userRepository.findByUsernameIgnoreCase("admin")).thenReturn(Optional.of(user));
        when(userRepository.save(any(AppUser.class))).thenAnswer(inv -> inv.getArgument(0));

        AppUser updated = service.changePassword("admin", "admin", "NewStrongPass123", "NewStrongPass123");

        assertThat(updated.isMustChangePassword()).isFalse();
        assertThat(passwordEncoder.matches("NewStrongPass123", updated.getPasswordHash())).isTrue();
    }

    @Test
    void rejectsUnknownUser() {
        when(userRepository.findByUsernameIgnoreCase("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.changePassword("missing", "admin", "NewStrongPass123", "NewStrongPass123"))
                .isInstanceOf(PasswordChangeException.class);
    }

    @Test
    void rejectsWrongCurrentPassword() {
        AppUser user = new AppUser("admin", passwordEncoder.encode("admin"), UserRole.ADMIN, true, true, Instant.now());
        when(userRepository.findByUsernameIgnoreCase("admin")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> service.changePassword("admin", "wrong", "NewStrongPass123", "NewStrongPass123"))
                .isInstanceOf(PasswordChangeException.class);
    }

    @Test
    void rejectsShortNewPassword() {
        AppUser user = new AppUser("admin", passwordEncoder.encode("admin"), UserRole.ADMIN, true, true, Instant.now());
        when(userRepository.findByUsernameIgnoreCase("admin")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> service.changePassword("admin", "admin", "short", "short"))
                .isInstanceOf(PasswordChangeException.class);
    }

    @Test
    void rejectsMismatchedConfirmation() {
        AppUser user = new AppUser("admin", passwordEncoder.encode("admin"), UserRole.ADMIN, true, true, Instant.now());
        when(userRepository.findByUsernameIgnoreCase("admin")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> service.changePassword("admin", "admin", "NewStrongPass123", "DifferentPass123"))
                .isInstanceOf(PasswordChangeException.class);
    }

    @Test
    void rejectsReusingCurrentPassword() {
        AppUser user = new AppUser("admin", passwordEncoder.encode("admin1234"), UserRole.ADMIN, true, true, Instant.now());
        when(userRepository.findByUsernameIgnoreCase("admin")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> service.changePassword("admin", "admin1234", "admin1234", "admin1234"))
                .isInstanceOf(PasswordChangeException.class);
    }

    @Test
    void rejectsNullCurrentPassword() {
        AppUser user = new AppUser("admin", passwordEncoder.encode("admin"), UserRole.ADMIN, true, true, Instant.now());
        when(userRepository.findByUsernameIgnoreCase("admin")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> service.changePassword("admin", null, "NewStrongPass123", "NewStrongPass123"))
                .isInstanceOf(PasswordChangeException.class);
    }

    @Test
    void rejectsNullNewPassword() {
        AppUser user = new AppUser("admin", passwordEncoder.encode("admin"), UserRole.ADMIN, true, true, Instant.now());
        when(userRepository.findByUsernameIgnoreCase("admin")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> service.changePassword("admin", "admin", null, null))
                .isInstanceOf(PasswordChangeException.class);
    }
}