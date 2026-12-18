package cc.ivera.iam.identity.interfaces.http;

import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.identity.application.service.PermissionApprovalUseCase;
import cc.ivera.iam.identity.domain.model.ApprovalRequestType;
import cc.ivera.iam.identity.domain.model.ApprovalStatus;
import cc.ivera.iam.identity.domain.model.PermissionApprovalRequest;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contract & IDOR security tests for {@link PermissionApprovalController} (DEF-002, DEF-014).
 */
class PermissionApprovalControllerContractTest {

    @Test
    void rejectsCrossTenantSpoofingWith403WhenTrustedDelegationContextIsActive() throws Exception {
        PermissionApprovalUseCase useCase = Mockito.mock(PermissionApprovalUseCase.class);
        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new PermissionApprovalController(useCase))
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();

        TrustedRequestContext trusted = new TrustedRequestContext(
                1001L, 2002L, 3003L, "tok-1", "req-1", Instant.now().plusSeconds(30));

        mockMvc.perform(get("/api/v1/approvals")
                        .param("tenantId", "9999")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trusted))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_TENANT_CONTEXT_MISMATCH"));

        mockMvc.perform(post("/api/v1/approvals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trusted)
                        .content("""
                                {
                                  "tenantId": 1001,
                                  "applicantUserId": 8888,
                                  "requestType": "ROLE_ASSIGN",
                                  "targetId": 500,
                                  "targetName": "AuditRole",
                                  "justification": "Need access"
                                }
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_SUBJECT_CONTEXT_MISMATCH"));
    }

    @Test
    void allowsMatchingTrustedContextAndReturnsCreated() throws Exception {
        PermissionApprovalUseCase useCase = Mockito.mock(PermissionApprovalUseCase.class);
        when(useCase.submitRequest(anyLong(), anyLong(), any(), anyLong(), anyString(), anyString(), anyInt()))
                .thenReturn(new PermissionApprovalRequest(
                        90001L, 1001L, 2002L, ApprovalRequestType.ROLE_ASSIGN, 500L, "AuditRole",
                        "Need access", 168, ApprovalStatus.IN_PROGRESS, "proc-1", "role_wf", 1,
                        null, null, null, 1L, Instant.now()));
        when(useCase.listRequests(1001L, null)).thenReturn(List.of());

        MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new PermissionApprovalController(useCase))
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();
        TrustedRequestContext trusted = new TrustedRequestContext(
                1001L, 2002L, 3003L, "tok-1", "req-1", Instant.now().plusSeconds(30));

        mockMvc.perform(post("/api/v1/approvals")
                        .contentType(MediaType.APPLICATION_JSON)
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trusted)
                        .content("""
                                {
                                  "tenantId": 1001,
                                  "applicantUserId": 2002,
                                  "requestType": "ROLE_ASSIGN",
                                  "targetId": 500,
                                  "targetName": "AuditRole",
                                  "justification": "Need access"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true));
    }
}
