package com.parkpulse.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.parkpulse.domain.AppUser;
import com.parkpulse.domain.UserRole;
import com.parkpulse.repository.AppUserRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

@ExtendWith(MockitoExtension.class)
class ParkPulseUserDetailsServiceTest {

    @Mock
    private AppUserRepository userRepository;

    @Test
    void loadsExistingUser() {
        AppUser user = new AppUser("admin", "hash", UserRole.ADMIN, true, true, Instant.now());
        when(userRepository.findByUsernameIgnoreCase("admin")).thenReturn(Optional.of(user));

        ParkPulseUserDetailsService service = new ParkPulseUserDetailsService(userRepository);
        UserDetails details = service.loadUserByUsername("admin");

        assertThat(details.getUsername()).isEqualTo("admin");
        assertThat(details.isEnabled()).isTrue();
        assertThat(((ParkPulseUserDetails) details).isMustChangePassword()).isTrue();
    }

    @Test
    void throwsWhenUserNotFound() {
        when(userRepository.findByUsernameIgnoreCase("unknown")).thenReturn(Optional.empty());

        ParkPulseUserDetailsService service = new ParkPulseUserDetailsService(userRepository);

        assertThatThrownBy(() -> service.loadUserByUsername("unknown"))
                .isInstanceOf(UsernameNotFoundException.class);
    }
}
