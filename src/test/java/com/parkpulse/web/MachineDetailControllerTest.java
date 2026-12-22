package com.parkpulse.web;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrlPattern;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.parkpulse.domain.AppUser;
import com.parkpulse.domain.DivergenceType;
import com.parkpulse.domain.InactivityBand;
import com.parkpulse.domain.Machine;
import com.parkpulse.domain.SourceRecord;
import com.parkpulse.domain.SourceType;
import com.parkpulse.domain.UserRole;
import com.parkpulse.security.ParkPulseUserDetails;
import com.parkpulse.security.SecurityConfig;
import com.parkpulse.service.DnsOfflineEstimate;
import com.parkpulse.service.DnsRecordSummary;
import com.parkpulse.service.MachineDetail;
import com.parkpulse.service.MachineDetailService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(MachineDetailController.class)
@Import(SecurityConfig.class)
class MachineDetailControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MachineDetailService machineDetailService;

    @Test
    void unauthenticatedUserRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/machines/10"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrlPattern("**/login"));
    }

    @Test
    void authenticatedUserSeesSideBySideSourceRecords() throws Exception {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        Machine machine = new Machine("PC-FIN-01", "PC-FIN-01", InactivityBand.ACTIVE, now);
        ReflectionTestUtils.setField(machine, "id", 10L);
        SourceRecord ad = new SourceRecord(machine, SourceType.AD, "ACTIVE", now, "{\"os\":\"Win11\"}", now);
        MachineDetail detail = new MachineDetail(
                machine, Set.of(DivergenceType.IN_AD_MISSING_GLPI), Map.of(SourceType.AD, ad));

        when(machineDetailService.findDetail(10L)).thenReturn(Optional.of(detail));

        String html = mockMvc.perform(get("/machines/10").with(user(viewer())))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/machine-detail"))
                .andExpect(content().string(containsString("PC-FIN-01")))
                .andExpect(content().string(containsString("Win11")))
                .andExpect(content().string(containsString("Ausente nesta fonte")))
                .andReturn()
                .getResponse()
                .getContentAsString();

        assertEquals(1, countOccurrences(html, "id=\"dns-source-card\""));
        assertEquals(1, countOccurrences(html, "Verificar DNS"));
        assertEquals(4, countOccurrences(html, "<article"));
        assertEquals(0, countOccurrences(html, "Abrir no GLPI"));
        assertEquals(0, countOccurrences(html, "Sem registro no DNS há aproximadamente"));
    }

    @Test
    void authenticatedUserSeesDnsOfflineEstimateWhenDnsMissingAndAdLastSeenExists() throws Exception {
        Instant adLastSeen = Instant.parse("2026-12-19T06:00:00Z");
        Machine machine = new Machine("PC-FIN-01", "PC-FIN-01", InactivityBand.WARNING, adLastSeen);
        ReflectionTestUtils.setField(machine, "id", 10L);
        SourceRecord ad = new SourceRecord(machine, SourceType.AD, "ACTIVE", adLastSeen, "{\"os\":\"Win11\"}", adLastSeen);
        DnsOfflineEstimate estimate = new DnsOfflineEstimate(adLastSeen, "2 dias e 4 horas");
        MachineDetail detail = new MachineDetail(
                machine, Set.of(), Map.of(SourceType.AD, ad), null, null, estimate);

        when(machineDetailService.findDetail(10L)).thenReturn(Optional.of(detail));

        mockMvc.perform(get("/machines/10").with(user(viewer())))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/machine-detail"))
                .andExpect(content().string(containsString("Nenhum registro encontrado para esta máquina na fonte informada.")))
                .andExpect(content().string(containsString("Sem registro no DNS há aproximadamente")))
                .andExpect(content().string(containsString("2 dias e 4 horas")));
    }

    @Test
    void checkDnsEndpointShowsOfflineEstimateWhenDnsRemainsMissing() throws Exception {
        Instant adLastSeen = Instant.parse("2026-12-19T06:00:00Z");
        Machine machine = new Machine("PC-FIN-01", "PC-FIN-01", InactivityBand.WARNING, adLastSeen);
        ReflectionTestUtils.setField(machine, "id", 10L);
        SourceRecord ad = new SourceRecord(machine, SourceType.AD, "ACTIVE", adLastSeen, "{}", adLastSeen);
        DnsOfflineEstimate estimate = new DnsOfflineEstimate(adLastSeen, "2 dias e 4 horas");
        MachineDetail detail = new MachineDetail(
                machine, Set.of(), Map.of(SourceType.AD, ad), null, null, estimate);

        when(machineDetailService.refreshDns(10L)).thenReturn(Optional.of(detail));

        mockMvc.perform(post("/machines/10/dns-check").with(user(viewer())).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/machine-dns-card :: dnsCard"))
                .andExpect(content().string(containsString("Sem registro no DNS há aproximadamente")))
                .andExpect(content().string(containsString("2 dias e 4 horas")));
    }

    @Test
    void authenticatedUserSeesGlpiLinkWhenUrlIsPresent() throws Exception {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        Machine machine = new Machine("PC-FIN-01", "PC-FIN-01", InactivityBand.ACTIVE, now);
        ReflectionTestUtils.setField(machine, "id", 10L);
        SourceRecord glpi = new SourceRecord(machine, SourceType.GLPI, "ACTIVE", now, "{\"id\":161}", now);
        MachineDetail detail = new MachineDetail(
                machine,
                Set.of(),
                Map.of(SourceType.GLPI, glpi),
                null,
                "https://glpi.corp.local/front/computer.form.php?id=161");

        when(machineDetailService.findDetail(10L)).thenReturn(Optional.of(detail));

        mockMvc.perform(get("/machines/10").with(user(viewer())))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/machine-detail"))
                .andExpect(content().string(containsString("Abrir no GLPI")))
                .andExpect(content().string(
                        containsString("href=\"https://glpi.corp.local/front/computer.form.php?id=161\"")))
                .andExpect(content().string(containsString("target=\"_blank\"")))
                .andExpect(content().string(containsString("rel=\"noopener noreferrer\"")));
    }

    private int countOccurrences(String text, String target) {
        return text.split(java.util.regex.Pattern.quote(target), -1).length - 1;
    }

    @Test
    void unknownMachineReturnsNotFound() throws Exception {
        when(machineDetailService.findDetail(999L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/machines/999").with(user(viewer())))
                .andExpect(status().isNotFound());
    }

    @Test
    void checkDnsEndpointReturnsUpdatedDnsCardFragment() throws Exception {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        Instant dnsTs = Instant.parse("2026-12-08T13:51:00Z");
        Machine machine = new Machine("PC-FIN-01", "PC-FIN-01", InactivityBand.ACTIVE, now);
        ReflectionTestUtils.setField(machine, "id", 10L);
        SourceRecord dns = new SourceRecord(
                machine, SourceType.DNS, "RESOLVED", now, "{\"ip\":\"10.1.1.50\"}", now);
        DnsRecordSummary summary = new DnsRecordSummary(List.of("10.1.1.50"), dnsTs, "RESOLVED", null);
        MachineDetail detail = new MachineDetail(
                machine, Set.of(), Map.of(SourceType.DNS, dns), summary);

        when(machineDetailService.refreshDns(10L)).thenReturn(Optional.of(detail));

        mockMvc.perform(post("/machines/10/dns-check").with(user(viewer())).with(csrf()))
                .andExpect(status().isOk())
                .andExpect(view().name("fragments/machine-dns-card :: dnsCard"))
                .andExpect(content().string(containsString("10.1.1.50")))
                .andExpect(content().string(containsString("RESOLVED")));
    }

    private ParkPulseUserDetails viewer() {
        return new ParkPulseUserDetails(new AppUser("viewer", "hash", UserRole.VIEWER, false, true, Instant.now()));
    }
}