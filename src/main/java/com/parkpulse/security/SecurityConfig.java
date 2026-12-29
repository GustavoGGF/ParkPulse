package com.parkpulse.security;

import com.parkpulse.config.ObservabilityProperties;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.savedrequest.RequestCache;
import org.springframework.security.web.session.HttpSessionEventPublisher;

/** Configuração principal de autenticação, autorização e troca obrigatória de senha. */
@Configuration
@EnableConfigurationProperties(ObservabilityProperties.class)
public class SecurityConfig {

    /** Define o encoder BCrypt para armazenamento seguro de senhas. */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /** Publica eventos de ciclo de vida da sessão HTTP (expiração e troca de ID). */
    @Bean
    public HttpSessionEventPublisher httpSessionEventPublisher() {
        return new HttpSessionEventPublisher();
    }

    /** Preserva apenas requisições GET navegáveis antes do redirecionamento para login. */
    @Bean
    public RequestCache requestCache() {
        HttpSessionRequestCache requestCache = new HttpSessionRequestCache();
        requestCache.setRequestMatcher(new NavigablePageRequestMatcher());
        requestCache.setMatchingRequestParameterName(null);
        return requestCache;
    }

    /** Redireciona após login para a URL salva validada ou para {@code /}. */
    @Bean
    public SafeLoginSuccessHandler safeLoginSuccessHandler(
            RequestCache requestCache,
            ObjectProvider<ActiveSessionRegistry> activeSessionRegistryProvider) {
        return new SafeLoginSuccessHandler(requestCache, activeSessionRegistryProvider.getIfAvailable());
    }

    /** Configura a cadeia de filtros HTTP com login em formulário e filtro de 1º acesso. */
    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            RequestCache requestCache,
            SafeLoginSuccessHandler safeLoginSuccessHandler,
            ObservabilityProperties observabilityProperties,
            ObjectProvider<ActiveSessionRegistry> activeSessionRegistryProvider) throws Exception {
        ActiveSessionRegistry activeSessionRegistry = activeSessionRegistryProvider.getIfAvailable();
        http
                .requestCache(cache -> cache.requestCache(requestCache))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers("/login", "/error", "/css/**", "/js/**", "/images/**").permitAll();
                    auth.requestMatchers("/actuator/health", "/actuator/info").permitAll();
                    if (observabilityProperties.prometheusPublic()) {
                        auth.requestMatchers("/actuator/prometheus").permitAll();
                    } else {
                        auth.requestMatchers("/actuator/prometheus").hasAnyRole("ADMIN", "METRICS_SCRAPER");
                    }
                    auth.requestMatchers("/settings/**", "/sync/**", "/divergences/actions/**").hasRole("ADMIN");
                    auth.anyRequest().authenticated();
                })
                .formLogin(login -> login
                        .loginPage("/login")
                        .successHandler(safeLoginSuccessHandler)
                        .permitAll())
                .logout(logout -> {
                    logout.logoutUrl("/logout")
                            .logoutSuccessUrl("/login?logout")
                            .permitAll();
                    if (activeSessionRegistry != null) {
                        logout.addLogoutHandler((request, response, authentication) -> {
                            HttpSession session = request.getSession(false);
                            if (session != null) {
                                activeSessionRegistry.removeSession(session.getId());
                            }
                        });
                    }
                })
                .addFilterBefore(
                        new PrometheusScrapeAuthFilter(observabilityProperties),
                        UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(new ForcePasswordChangeFilter(), UsernamePasswordAuthenticationFilter.class);
        if (activeSessionRegistry != null) {
            http.addFilterAfter(
                    new ActiveSessionTrackingFilter(activeSessionRegistry),
                    UsernamePasswordAuthenticationFilter.class);
        }
        return http.build();
    }
}