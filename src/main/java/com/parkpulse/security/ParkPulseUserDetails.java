package com.parkpulse.security;

import com.parkpulse.domain.AppUser;
import com.parkpulse.domain.UserRole;
import java.util.Collection;
import java.util.List;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

/** Principal autenticado do ParkPulse expondo a flag de troca obrigatória de senha. */
public class ParkPulseUserDetails implements UserDetails {

    private final String username;
    private final String passwordHash;
    private final UserRole role;
    private final boolean mustChangePassword;
    private final boolean enabled;

    public ParkPulseUserDetails(AppUser user) {
        this.username = user.getUsername();
        this.passwordHash = user.getPasswordHash();
        this.role = user.getRole();
        this.mustChangePassword = user.isMustChangePassword();
        this.enabled = user.isEnabled();
    }

    /** Indica se o usuário precisa alterar a senha antes de acessar o sistema. */
    public boolean isMustChangePassword() {
        return mustChangePassword;
    }

    /** Retorna o perfil de acesso do usuário. */
    public UserRole getRole() {
        return role;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }
}
