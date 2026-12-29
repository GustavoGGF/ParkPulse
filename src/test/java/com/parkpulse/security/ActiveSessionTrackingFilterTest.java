package com.parkpulse.security;

import com.parkpulse.domain.AppUser;
import com.parkpulse.domain.UserRole;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class ActiveSessionTrackingFilterTest {

    @Mock
    private ActiveSessionRegistry activeSessionRegistry;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void recordsActivityForAuthenticatedUserOnAppPath() throws Exception {
        AppUser user = new AppUser("admin", "hash", UserRole.ADMIN, false, true, Instant.now());
        ParkPulseUserDetails details = new ParkPulseUserDetails(user);
        Authentication auth = new UsernamePasswordAuthenticationToken(details, null, details.getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);

        ActiveSessionTrackingFilter filter = new ActiveSessionTrackingFilter(activeSessionRegistry);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/settings/sessions");
        request.setServletPath("/settings/sessions");

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        verify(activeSessionRegistry).recordActivity(request, auth);
    }

    @Test
    void skipsStaticResourcesAndUnauthenticatedRequests() throws Exception {
        ActiveSessionTrackingFilter filter = new ActiveSessionTrackingFilter(activeSessionRegistry);

        MockHttpServletRequest cssRequest = new MockHttpServletRequest("GET", "/css/app.css");
        cssRequest.setServletPath("/css/app.css");
        filter.doFilter(cssRequest, new MockHttpServletResponse(), new MockFilterChain());

        MockHttpServletRequest anonRequest = new MockHttpServletRequest("GET", "/");
        anonRequest.setServletPath("/");
        filter.doFilter(anonRequest, new MockHttpServletResponse(), new MockFilterChain());

        verifyNoInteractions(activeSessionRegistry);
    }
}
