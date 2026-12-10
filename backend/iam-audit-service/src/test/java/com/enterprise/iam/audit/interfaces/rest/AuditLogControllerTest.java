package com.enterprise.iam.audit.interfaces.rest;

import com.enterprise.iam.audit.application.model.RecordAuditLogResult;
import com.enterprise.iam.audit.application.query.AuditLogQuery;
import com.enterprise.iam.audit.application.service.QueryAuditLogUseCase;
import com.enterprise.iam.audit.application.service.RecordAuditLogUseCase;
import com.enterprise.iam.audit.domain.model.AuditLog;
import com.enterprise.iam.common.security.delegation.TrustedRequestContext;
import com.enterprise.iam.security.delegation.TrustedDelegationFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuditLogControllerTest {

    private RecordAuditLogUseCase recordUseCase;
    private QueryAuditLogUseCase queryUseCase;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        recordUseCase = Mockito.mock(RecordAuditLogUseCase.class);
        queryUseCase = Mockito.mock(QueryAuditLogUseCase.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new AuditLogController(recordUseCase, queryUseCase)).build();
    }

    @Test
    void queryUsesTrustedDelegationTenantAndReturnsLogs() throws Exception {
        TrustedRequestContext ctx = new TrustedRequestContext(
                1001L, 2001L, 3001L, "iam-audit-service", "jti-1", Instant.now().plusSeconds(30));
        when(queryUseCase.query(any(AuditLogQuery.class))).thenReturn(List.of(
                new AuditLog(9001L, 1001L, 2001L, "user.login", "USER", 2001L, "{}", Instant.parse("2026-12-10T00:00:00Z"))));

        mockMvc.perform(get("/admin/v1/audit/logs")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("OK"))
                .andExpect(jsonPath("$.data[0].action").value("user.login"));

        ArgumentCaptor<AuditLogQuery> captor = ArgumentCaptor.forClass(AuditLogQuery.class);
        verify(queryUseCase).query(captor.capture());
        assertThat(captor.getValue().tenantId()).isEqualTo(1001L);
    }

    @Test
    void queryRejectsCrossTenantSpoofingWith403ErrorEnvelope() throws Exception {
        TrustedRequestContext ctx = new TrustedRequestContext(
                1001L, 2001L, 3001L, "iam-audit-service", "jti-2", Instant.now().plusSeconds(30));

        mockMvc.perform(get("/admin/v1/audit/logs")
                        .param("tenantId", "9999")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("IAM_TENANT_CONTEXT_MISMATCH"));
    }

    @Test
    void queryRejectsMissingTenantWithoutDelegationWith400ErrorEnvelope() throws Exception {
        mockMvc.perform(get("/admin/v1/audit/logs"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("IAM_INVALID_REQUEST"));
    }

    @Test
    void recordCreatesAuditLogWith201() throws Exception {
        when(recordUseCase.record(any()))
                .thenReturn(new RecordAuditLogResult(777L, 1001L, 2001L, "role.assign"));

        mockMvc.perform(post("/internal/v1/audit/logs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "tenantId": 1001,
                                  "actorId": 2001,
                                  "action": "role.assign",
                                  "resourceType": "ROLE",
                                  "resourceId": 3001,
                                  "detail": "{}"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value("CREATED"));
    }
}
