package cc.ivera.iam.auth.interfaces.http;

import cc.ivera.iam.auth.application.service.SessionQueryUseCase;
import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies Fail-Closed tenant context enforcement and PEP annotations on AdminSessionController (DEF-065 / DEF-066).
 */
class AdminSessionControllerTest {

    private SessionQueryUseCase sessionQueryUseCase;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        sessionQueryUseCase = Mockito.mock(SessionQueryUseCase.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new AdminSessionController(sessionQueryUseCase))
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();
    }

    @Test
    void listSessionsDeclaresReadPermission() throws Exception {
        Method method = AdminSessionController.class.getMethod(
                "listSessions", Long.class, Long.class, String.class, int.class, int.class, HttpServletRequest.class);
        RequirePermission perm = method.getAnnotation(RequirePermission.class);
        assertThat(perm).isNotNull();
        assertThat(perm.resource()).isEqualTo("session");
        assertThat(perm.operation()).isEqualTo("read");
    }

    @Test
    void listSessionsRejectsMissingTenantAndCrossTenantSpoofing() throws Exception {
        mockMvc.perform(get("/admin/v1/sessions")
                        .requestAttr(TrustedDelegationFilter.UNTRUSTED_CONTEXT_ALLOWED_ATTRIBUTE, true))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IAM_INVALID_REQUEST"));

        TrustedRequestContext ctx = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));
        mockMvc.perform(get("/admin/v1/sessions")
                        .header("X-Tenant-Id", "9999")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_TENANT_CONTEXT_MISMATCH"));

        when(sessionQueryUseCase.listSessions(1001L, null, null, 1, 20))
                .thenReturn(new SessionQueryUseCase.SessionPageResult(List.of(), 0L, 1, 20));
        mockMvc.perform(get("/admin/v1/sessions")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
        verify(sessionQueryUseCase).listSessions(eq(1001L), eq(null), eq(null), eq(1), eq(20));
    }
}
