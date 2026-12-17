package com.parkpulse.security;

import com.parkpulse.repository.AppUserRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Carrega usuários do ParkPulse para autenticação no Spring Security. */
@Service
public class ParkPulseUserDetailsService implements UserDetailsService {

    private final AppUserRepository userRepository;

    public ParkPulseUserDetailsService(AppUserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /** Busca o usuário pelo nome e retorna os detalhes de autenticação. */
    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        return userRepository.findByUsernameIgnoreCase(username)
                .map(ParkPulseUserDetails::new)
                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + username));
    }
}
