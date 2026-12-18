package cc.ivera.iam.file.interfaces.rest;

import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.file.application.service.FileWatermarkAndDlpUseCase;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies Fail-Closed tenant resolution and PEP annotations on FileV2GovernanceController (DEF-065 / DEF-066).
 */
class FileV2GovernanceControllerSecurityTest {

    private FileWatermarkAndDlpUseCase governanceUseCase;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        governanceUseCase = Mockito.mock(FileWatermarkAndDlpUseCase.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new FileV2GovernanceController(governanceUseCase))
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();
    }

    @Test
    void readEndpointsDeclareFileGovernanceReadPermission() throws Exception {
        Method drDrills = FileV2GovernanceController.class.getMethod(
                "listDrDrills", Long.class, Long.class, HttpServletRequest.class);
        RequirePermission drPerm = drDrills.getAnnotation(RequirePermission.class);
        assertThat(drPerm).isNotNull();
        assertThat(drPerm.resource()).isEqualTo("file-governance");
        assertThat(drPerm.operation()).isEqualTo("read");

        Method watermark = FileV2GovernanceController.class.getMethod(
                "getWatermark", long.class, Long.class, Long.class, Long.class, HttpServletRequest.class);
        RequirePermission wmPerm = watermark.getAnnotation(RequirePermission.class);
        assertThat(wmPerm).isNotNull();
        assertThat(wmPerm.resource()).isEqualTo("file-governance");
        assertThat(wmPerm.operation()).isEqualTo("read");
    }

    @Test
    void listDrDrillsRejectsMissingTenantAndCrossTenantSpoofing() throws Exception {
        mockMvc.perform(get("/api/v1/files/dr-drills")
                        .requestAttr(TrustedDelegationFilter.UNTRUSTED_CONTEXT_ALLOWED_ATTRIBUTE, true))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IAM_INVALID_REQUEST"));

        TrustedRequestContext ctx = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));
        mockMvc.perform(get("/api/v1/files/dr-drills")
                        .param("tenantId", "9999")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_TENANT_CONTEXT_MISMATCH"));

        when(governanceUseCase.listDrDrills(1001L)).thenReturn(List.of());
        mockMvc.perform(get("/api/v1/files/dr-drills")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }

    @Test
    void watermarkRejectsCrossUserSpoofing() throws Exception {
        TrustedRequestContext ctx = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));
        mockMvc.perform(get("/api/v1/files/77/watermark")
                        .param("userId", "9999")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_SUBJECT_CONTEXT_MISMATCH"));
    }
}
