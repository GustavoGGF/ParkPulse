package com.parkpulse.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.flash;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.model;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

import com.parkpulse.service.TlsConfigService;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(TlsSettingsController.class)
class TlsSettingsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TlsConfigService tlsConfigService;

    @Test
    void viewDisplaysTlsSettingsPage() throws Exception {
        TlsConfigForm form = new TlsConfigForm();
        form.setHttpsPublicPort(8443);
        when(tlsConfigService.getForm()).thenReturn(form);
        when(tlsConfigService.isExportConfigured()).thenReturn(true);

        mockMvc.perform(get("/settings/tls").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/settings-tls"))
                .andExpect(model().attribute("activeNav", "settings"))
                .andExpect(model().attribute("activeSettingsTab", "tls"))
                .andExpect(model().attribute("exportConfigured", true))
                .andExpect(model().attribute("httpsUrl", "https://localhost:8443"));
    }

    @Test
    void viewOmitsDefaultPort443FromHttpsUrl() throws Exception {
        TlsConfigForm form = new TlsConfigForm();
        form.setEnabled(true);
        form.setHttpsPublicPort(443);
        when(tlsConfigService.getForm()).thenReturn(form);
        when(tlsConfigService.isExportConfigured()).thenReturn(false);

        mockMvc.perform(get("/settings/tls").with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(model().attribute("exportConfigured", false))
                .andExpect(model().attribute("httpsUrl", "https://localhost"));
    }

    @Test
    void saveUploadsFilesAndRedirects() throws Exception {
        MockMultipartFile cert = new MockMultipartFile(
                "certificateFile", "tls.crt", "application/x-x509-ca-cert",
                "-----BEGIN CERTIFICATE-----\nabc\n-----END CERTIFICATE-----".getBytes(StandardCharsets.UTF_8));
        MockMultipartFile key = new MockMultipartFile(
                "privateKeyFile", "tls.key", "application/octet-stream",
                "-----BEGIN PRIVATE KEY-----\nabc\n-----END PRIVATE KEY-----".getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/settings/tls")
                        .file(cert)
                        .file(key)
                        .param("enabled", "true")
                        .param("redirectHttp", "true")
                        .param("httpsPublicPort", "8443")
                        .with(csrf())
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/tls"))
                .andExpect(flash().attribute("saved", true));

        verify(tlsConfigService).save(any(TlsConfigForm.class), any(), any());
    }

    @Test
    void saveShowsErrorMessageWhenServiceRejectsInput() throws Exception {
        when(tlsConfigService.getForm()).thenReturn(new TlsConfigForm());
        doThrow(new IllegalArgumentException("Certificado PEM inválido"))
                .when(tlsConfigService).save(any(TlsConfigForm.class), any(), any());

        mockMvc.perform(multipart("/settings/tls")
                        .param("enabled", "true")
                        .param("httpsPublicPort", "8443")
                        .with(csrf())
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(view().name("pages/settings-tls"))
                .andExpect(model().attribute("errorMessage", "Certificado PEM inválido"));
    }

    @Test
    void removeDeletesCertificateAndRedirects() throws Exception {
        mockMvc.perform(post("/settings/tls/remove")
                        .with(csrf())
                        .with(user("admin").roles("ADMIN")))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/settings/tls"))
                .andExpect(flash().attribute("removed", true));

        verify(tlsConfigService).removeCertificate();
    }
}
