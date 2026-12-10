package com.enterprise.iam.authorization.interfaces.http;

import com.enterprise.iam.authorization.application.service.AuthorizationCheckUseCase;
import com.enterprise.iam.authorization.application.service.BootstrapTenantPermissionsUseCase;
import com.enterprise.iam.authorization.application.service.ExplainDecisionUseCase;
import com.enterprise.iam.authorization.application.service.PermissionCodeCheckUseCase;
import com.enterprise.iam.authorization.domain.model.AuthorizationDecision;
import com.enterprise.iam.authorization.domain.model.AuthorizationReason;
import com.enterprise.iam.authorization.domain.model.AuthorizationResult;
import com.enterprise.iam.authorization.infrastructure.persistence.InMemoryAuthorizationDecisionRecordRepository;
import com.enterprise.iam.common.security.delegation.TrustedRequestContext;
import com.enterprise.iam.security.delegation.TrustedDelegationFilter;
import com.enterprise.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Verifies tenant isolation and PEP protection on admin decision explanation (DEF-062).
 */
class AuthorizationCheckControllerExplainTest {

    private InMemoryAuthorizationDecisionRecordRepository recordRepository;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        recordRepository = new InMemoryAuthorizationDecisionRecordRepository();
        AuthorizationCheckController controller = new AuthorizationCheckController(
                Mockito.mock(AuthorizationCheckUseCase.class),
                new ExplainDecisionUseCase(recordRepository),
                Mockito.mock(PermissionCodeCheckUseCase.class),
                Mockito.mock(BootstrapTenantPermissionsUseCase.class));
        mockMvc = MockMvcBuilders.standaloneSetup(controller).build();
    }

    @Test
    void adminExplainDeclaresRequirePermission() throws Exception {
        Method method = AuthorizationCheckController.class.getMethod(
                "explainAdmin", long.class, Long.class, HttpServletRequest.class);
        RequirePermission perm = method.getAnnotation(RequirePermission.class);
        assertThat(perm).isNotNull();
        assertThat(perm.resource()).isEqualTo("authorization");
        assertThat(perm.operation()).isEqualTo("explain");
    }

    @Test
    void adminExplainAllowsSameTenantAndBlocksCrossTenantIdor() throws Exception {
        AuthorizationResult decision = new AuthorizationResult(
                AuthorizationDecision.ALLOW,
                AuthorizationReason.GRANT_ALLOW,
                5001L,
                1L,
                List.of(9001L),
                Map.of(),
                Instant.parse("2026-12-10T00:00:00Z"));
        recordRepository.record(1001L, decision);

        TrustedRequestContext ownerCtx = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));
        mockMvc.perform(get("/admin/v1/authorization/decisions/5001/explain")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ownerCtx))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.decision").value("ALLOW"));

        TrustedRequestContext otherTenantCtx = new TrustedRequestContext(
                2002L, 2009L, 3009L, "tok-2", "req-2", Instant.now().plusSeconds(30));
        mockMvc.perform(get("/admin/v1/authorization/decisions/5001/explain")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, otherTenantCtx))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("IAM_AUTHZ_DECISION_NOT_FOUND"));

        mockMvc.perform(get("/admin/v1/authorization/decisions/5001/explain")
                        .param("tenantId", "1001")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, otherTenantCtx))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_TENANT_CONTEXT_MISMATCH"));
    }
}
