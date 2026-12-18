package cc.ivera.iam.authorization.interfaces.http;

import cc.ivera.iam.authorization.application.service.AuthorizationCheckUseCase;
import cc.ivera.iam.authorization.application.service.BootstrapTenantPermissionsUseCase;
import cc.ivera.iam.authorization.application.service.ExplainDecisionUseCase;
import cc.ivera.iam.authorization.application.service.PermissionCodeCheckUseCase;
import cc.ivera.iam.authorization.domain.model.AuthorizationDecision;
import cc.ivera.iam.authorization.domain.model.AuthorizationReason;
import cc.ivera.iam.authorization.domain.model.AuthorizationResult;
import cc.ivera.iam.authorization.infrastructure.persistence.InMemoryAuthorizationDecisionRecordRepository;
import cc.ivera.iam.authorization.interfaces.http.dto.SimulateAuthorizationRequest;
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
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contract & security tests for POST /admin/v1/authorization/simulate (DEF-181 / SPEC §6.5).
 */
class AuthorizationSimulateControllerTest {

    private PermissionCodeCheckUseCase permissionCodeCheckUseCase;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        permissionCodeCheckUseCase = Mockito.mock(PermissionCodeCheckUseCase.class);
        AuthorizationCheckController controller = new AuthorizationCheckController(
                Mockito.mock(AuthorizationCheckUseCase.class),
                new ExplainDecisionUseCase(new InMemoryAuthorizationDecisionRecordRepository()),
                permissionCodeCheckUseCase,
                Mockito.mock(BootstrapTenantPermissionsUseCase.class));
        mockMvc = MockMvcBuilders
                .standaloneSetup(controller)
                .defaultRequest(post("/").accept(MediaType.APPLICATION_JSON))
                .build();
    }

    @Test
    void simulateAdminDeclaresRequirePermission() throws Exception {
        Method method = AuthorizationCheckController.class.getMethod(
                "simulateAdmin", Long.class, SimulateAuthorizationRequest.class, HttpServletRequest.class);
        RequirePermission perm = method.getAnnotation(RequirePermission.class);
        assertThat(perm).isNotNull();
        assertThat(perm.resource()).isEqualTo("authorization");
        assertThat(perm.operation()).isEqualTo("explain");
    }

    @Test
    void simulateAdminReturnsStringIdsNumericVersionAndObligationSteps() throws Exception {
        long largeDecisionId = 9_007_199_254_740_993L;
        long largeGrantId = 9_007_199_254_740_999L;
        AuthorizationResult result = new AuthorizationResult(
                AuthorizationDecision.ALLOW,
                AuthorizationReason.GRANT_ALLOW,
                largeDecisionId,
                7L,
                List.of(largeGrantId),
                Map.of("dataScopes", List.of("DEPT")),
                Instant.parse("2026-12-16T00:00:00Z"));
        when(permissionCodeCheckUseCase.check(
                eq(1001L), eq(2001L), eq(3001L), eq("user"), eq("read"),
                isNull(), anyString(), any()))
                .thenReturn(result);

        TrustedRequestContext ctx = new TrustedRequestContext(
                1001L, 9999L, 3001L, "tok-sim", "req-sim", Instant.now().plusSeconds(30));

        mockMvc.perform(post("/admin/v1/authorization/simulate")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "subjectId": 2001,
                                  "resourceCode": "user",
                                  "operationCode": "read",
                                  "context": {"deptId": 100}
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.decisionId").value(String.valueOf(largeDecisionId)))
                .andExpect(jsonPath("$.data.decision").value("ALLOW"))
                .andExpect(jsonPath("$.data.reasonCode").value("IAM_AUTHZ_GRANT_ALLOW"))
                .andExpect(jsonPath("$.data.permissionVersion").value(7))
                .andExpect(jsonPath("$.data.matchedGrantIds[0]").value(String.valueOf(largeGrantId)))
                .andExpect(jsonPath("$.data.sanitizedSteps[0]").value("target=user:read"))
                .andExpect(jsonPath("$.data.obligations.dataScopes[0]").value("DEPT"));
    }

    @Test
    void simulateAdminRejectsCrossTenantHeaderSpoofing() throws Exception {
        TrustedRequestContext ctx = new TrustedRequestContext(
                1001L, 9999L, 3001L, "tok-sim", "req-sim", Instant.now().plusSeconds(30));

        mockMvc.perform(post("/admin/v1/authorization/simulate")
                        .header("X-Tenant-Id", "2002")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "subjectId": 2001,
                                  "resourceCode": "user",
                                  "operationCode": "read"
                                }
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_TENANT_CONTEXT_MISMATCH"));
    }

    @Test
    void simulateAdminReturnsDenyOutcomeWhenEngineDenies() throws Exception {
        AuthorizationResult denied = new AuthorizationResult(
                AuthorizationDecision.DENY,
                AuthorizationReason.NO_MATCHING_GRANT,
                5002L,
                3L,
                List.of(),
                Map.of(),
                Instant.parse("2026-12-16T00:00:00Z"));
        when(permissionCodeCheckUseCase.check(
                anyLong(), anyLong(), anyLong(), eq("role"), eq("delete"),
                isNull(), anyString(), isNull()))
                .thenReturn(denied);

        TrustedRequestContext ctx = new TrustedRequestContext(
                1001L, 9999L, 3001L, "tok-sim", "req-sim", Instant.now().plusSeconds(30));

        mockMvc.perform(post("/admin/v1/authorization/simulate")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "subjectId": 2001,
                                  "resourceCode": "role",
                                  "operationCode": "delete"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.decision").value("DENY"))
                .andExpect(jsonPath("$.data.matchedGrantIds").isEmpty());
    }
}
