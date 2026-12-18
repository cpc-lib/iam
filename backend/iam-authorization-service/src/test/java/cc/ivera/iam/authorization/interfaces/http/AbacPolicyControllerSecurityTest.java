package cc.ivera.iam.authorization.interfaces.http;

import cc.ivera.iam.authorization.application.service.AbacPolicyUseCase;
import cc.ivera.iam.authorization.domain.model.AbacPolicy;
import cc.ivera.iam.authorization.domain.model.GrantEffect;
import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Security regression tests for AbacPolicyController blocking cross-tenant JSON body IDOR (DEF-071).
 */
class AbacPolicyControllerSecurityTest {

    private AbacPolicyUseCase useCase;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        useCase = Mockito.mock(AbacPolicyUseCase.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new AbacPolicyController(useCase))
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();
    }

    @Test
    void createRejectsCrossTenantBodyTenantIdWith403() throws Exception {
        TrustedRequestContext trusted = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));

        mockMvc.perform(post("/api/v1/abac-policies")
                        .header("X-Tenant-Id", "1001")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trusted)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tenantId": 9999,
                                  "policyCode": "evil-policy",
                                  "policyName": "Evil Policy",
                                  "resourceType": "user",
                                  "operation": "read",
                                  "effect": "ALLOW",
                                  "priority": 100,
                                  "conditionExpr": "subject.level >= 1"
                                }
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_TENANT_CONTEXT_MISMATCH"));

        verify(useCase, never()).create(anyLong(), anyString(), anyString(), anyString(), anyString(),
                any(), any(), anyString(), any(), any());
    }

    @Test
    void updateStatusRejectsCrossTenantBodyTenantIdWith403() throws Exception {
        TrustedRequestContext trusted = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));

        mockMvc.perform(post("/api/v1/abac-policies/55/status")
                        .header("X-Tenant-Id", "1001")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trusted)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tenantId\": 9999, \"status\": \"DISABLED\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_TENANT_CONTEXT_MISMATCH"));

        verify(useCase, never()).updateStatus(anyLong(), anyLong(), anyString(), any());
    }

    @Test
    void createAllowsMatchingTrustedTenantAndMissingTenantReturns400() throws Exception {
        TrustedRequestContext trusted = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-1", "req-1", Instant.now().plusSeconds(30));
        Instant now = Instant.parse("2026-12-10T00:00:00Z");
        when(useCase.create(anyLong(), anyString(), anyString(), anyString(), anyString(),
                any(), anyInt(), anyString(), any(), any()))
                .thenReturn(new AbacPolicy(88L, 1001L, "p1", "Policy 1", "user", "read",
                        GrantEffect.ALLOW, 10, "true", null, "ACTIVE", 1L, now, now));

        mockMvc.perform(post("/api/v1/abac-policies")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trusted)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "policyCode": "p1",
                                  "policyName": "Policy 1",
                                  "resourceType": "user",
                                  "operation": "read",
                                  "effect": "ALLOW",
                                  "priority": 10,
                                  "conditionExpr": "true"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.tenantId").value("1001"));

        mockMvc.perform(post("/api/v1/abac-policies")
                        .requestAttr(TrustedDelegationFilter.UNTRUSTED_CONTEXT_ALLOWED_ATTRIBUTE, true)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "policyCode": "p1",
                                  "policyName": "Policy 1",
                                  "resourceType": "user",
                                  "operation": "read",
                                  "effect": "ALLOW",
                                  "priority": 10,
                                  "conditionExpr": "true"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IAM_INVALID_REQUEST"));
    }
}
