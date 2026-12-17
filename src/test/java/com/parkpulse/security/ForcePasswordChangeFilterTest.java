package com.parkpulse.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.parkpulse.domain.AppUser;
import com.parkpulse.domain.UserRole;
import jakarta.servlet.FilterChain;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class ForcePasswordChangeFilterTest {

    private final ForcePasswordChangeFilter filter = new ForcePasswordChangeFilter();

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void redirectsToChangePasswordWhenFlagIsTrue() throws Exception {
        authenticate(true);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertThat(response.getRedirectedUrl()).isEqualTo("/change-password");
        verify(chain, never()).doFilter(request, response);
    }

    @Test
    void allowsChangePasswordAndLogoutWhenFlagIsTrue() throws Exception {
        authenticate(true);
        for (String path : new String[]{"/change-password", "/logout", "/css/app.css"}) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
            MockHttpServletResponse response = new MockHttpServletResponse();
            FilterChain chain = mock(FilterChain.class);

            filter.doFilter(request, response, chain);

            assertThat(response.getRedirectedUrl()).isNull();
            verify(chain).doFilter(request, response);
        }
    }

    @Test
    void allowsNormalRoutesWhenFlagIsFalse() throws Exception {
        authenticate(false);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = mock(FilterChain.class);

        filter.doFilter(request, response, chain);

        assertThat(response.getRedirectedUrl()).isNull();
        verify(chain).doFilter(request, response);
    }

    private void authenticate(boolean mustChangePassword) {
        AppUser user = new AppUser("admin", "hash", UserRole.ADMIN, mustChangePassword, true, Instant.now());
        ParkPulseUserDetails details = new ParkPulseUserDetails(user);
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(details, details.getPassword(), details.getAuthorities()));
    }
}
