package com.parkpulse.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.parkpulse.domain.AppUser;
import com.parkpulse.domain.UserRole;
import com.parkpulse.repository.AppUserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class DefaultAdminSeederTest {

    @Mock
    private AppUserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Test
    void createsDefaultAdminWhenMissing() {
        AdminSeedProperties props = new AdminSeedProperties("admin", "admin");
        DefaultAdminSeeder seeder = new DefaultAdminSeeder(userRepository, passwordEncoder, props);

        when(userRepository.existsByUsernameIgnoreCase("admin")).thenReturn(false);
        when(passwordEncoder.encode("admin")).thenReturn("$2a$10$hashed");

        seeder.run(new DefaultApplicationArguments());

        ArgumentCaptor<AppUser> captor = ArgumentCaptor.forClass(AppUser.class);
        verify(userRepository).save(captor.capture());

        AppUser saved = captor.getValue();
        assertThat(saved.getUsername()).isEqualTo("admin");
        assertThat(saved.getPasswordHash()).isEqualTo("$2a$10$hashed");
        assertThat(saved.getRole()).isEqualTo(UserRole.ADMIN);
        assertThat(saved.isMustChangePassword()).isTrue();
        assertThat(saved.isEnabled()).isTrue();
    }

    @Test
    void skipsSeedWhenAdminAlreadyExists() {
        AdminSeedProperties props = new AdminSeedProperties("admin", "admin");
        DefaultAdminSeeder seeder = new DefaultAdminSeeder(userRepository, passwordEncoder, props);

        when(userRepository.existsByUsernameIgnoreCase("admin")).thenReturn(true);

        seeder.run(new DefaultApplicationArguments());

        verify(userRepository, never()).save(any());
    }
}
