package com.parkpulse.web;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.parkpulse.domain.AppUser;
import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.UserRole;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.security.SecurityConfig;
import com.parkpulse.service.DivergenceFilter;
import com.parkpulse.service.DivergencePage;
import com.parkpulse.service.DivergenceQueryService;
import com.parkpulse.service.MachineDivergence;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(DivergenceController.class)
@Import(SecurityConfig.class)
class DivergenceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DivergenceQueryService divergenceQueryService;

    @Test
    void unauthenticatedUserRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/divergences"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    void authenticatedUserSeesDivergencesPage() throws Exception {
        ParkPulseUserDetails details = viewer();
        Machine machine = new Machine("PC-FIN-01", "PC-FIN-01", InactivityBand.WARNING, Instant.parse("2026-12-21T10:00:00Z"));
        ReflectionTestUtils.setField(machine, "id", 10L);
        MachineDivergence item = new MachineDivergence(
                machine, Set.of(SourceType.AD), Set.of(DivergenceType.IN_AD_MISSING_GLPI));
        DivergencePage page = new DivergencePage(List.of(item), 0, 20, 1, 1);

        when(divergenceQueryService.findPage(any(DivergenceFilter.class), eq(0), eq(20))).thenReturn(page);

        mockMvc.perform(get("/divergences").with(user(details)))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/divergences"))
                .andExpect(model().attribute("activeNav", "divergences"))
                .andExpect(content().string(containsString("PC-FIN-01")))
                .andExpect(content().string(containsString("/machines/10")));
    }

    @Test
    void tableFragmentPassesFiltersAndPaginationToService() throws Exception {
        ParkPulseUserDetails details = viewer();
        DivergenceFilter expectedFilter = new DivergenceFilter(
                DivergenceType.IN_AD_MISSING_GLPI, InactivityBand.WARNING, SourceType.AD, "fin");
        DivergencePage emptyPage = new DivergencePage(List.of(), 1, 10, 0, 0);

        when(divergenceQueryService.findPage(eq(expectedFilter), eq(1), eq(10))).thenReturn(emptyPage);

        mockMvc.perform(get("/divergences/table")
                        .with(user(details))
                        .param("inactivityBand", "WARNING")
                        .param("divergenceType", "IN_AD_MISSING_GLPI")
                        .param("sourceType", "AD")
                        .param("hostname", "fin")
                        .param("page", "1")
                        .param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/divergence-table :: table"))
                .andExpect(content().string(containsString("Nenhuma máquina encontrada")));

        verify(divergenceQueryService).findPage(expectedFilter, 1, 10);
    }

    private ParkPulseUserDetails viewer() {
        return new ParkPulseUserDetails(new AppUser("viewer", "hash", UserRole.VIEWER, false, true, Instant.now()));
    }
}
