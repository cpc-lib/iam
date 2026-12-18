package cc.ivera.iam.audit.interfaces.rest;

import cc.ivera.iam.audit.application.query.DeadLetterQuery;
import cc.ivera.iam.audit.application.service.DiscardDeadLetterUseCase;
import cc.ivera.iam.audit.application.service.ListDeadLettersUseCase;
import cc.ivera.iam.audit.application.service.ReplayDeadLetterUseCase;
import cc.ivera.iam.audit.domain.model.DeadLetterMessage;
import cc.ivera.iam.audit.domain.model.DeadLetterNotFoundException;
import cc.ivera.iam.audit.domain.model.DeadLetterStateException;
import cc.ivera.iam.audit.domain.model.DeadLetterStatus;
import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
import cc.ivera.iam.security.permission.PermissionCheckCommand;
import cc.ivera.iam.security.permission.PermissionDecisionClient;
import cc.ivera.iam.security.permission.PermissionEnforcementInterceptor;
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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DeadLetterControllerTest {

    private static final Instant NOW = Instant.parse("2026-12-12T00:00:00Z");

    private ListDeadLettersUseCase listUseCase;
    private ReplayDeadLetterUseCase replayUseCase;
    private DiscardDeadLetterUseCase discardUseCase;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        listUseCase = Mockito.mock(ListDeadLettersUseCase.class);
        replayUseCase = Mockito.mock(ReplayDeadLetterUseCase.class);
        discardUseCase = Mockito.mock(DiscardDeadLetterUseCase.class);
        mockMvc = MockMvcBuilders
                .standaloneSetup(new DeadLetterController(listUseCase, replayUseCase, discardUseCase))
                .setControllerAdvice(new AuditExceptionHandler())
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();
    }

    @Test
    void listUsesTrustedTenantAndClampsLimit() throws Exception {
        when(listUseCase.list(any(DeadLetterQuery.class))).thenReturn(List.of(pending(9001L)));

        mockMvc.perform(get("/admin/v1/audit/dead-letters")
                        .param("limit", "1000")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].queueName").value("iam.audit.auth-login.dlq"))
                .andExpect(jsonPath("$.data[0].status").value("PENDING"))
                .andExpect(jsonPath("$.data[0].id").value("9001"));

        ArgumentCaptor<DeadLetterQuery> captor = ArgumentCaptor.forClass(DeadLetterQuery.class);
        verify(listUseCase).list(captor.capture());
        assertThat(captor.getValue().tenantId()).isEqualTo(1001L);
        assertThat(captor.getValue().limit()).isEqualTo(200);
    }

    @Test
    void listRejectsCrossTenantSpoofing() throws Exception {
        mockMvc.perform(get("/admin/v1/audit/dead-letters")
                        .param("tenantId", "9999")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_TENANT_CONTEXT_MISMATCH"));
    }

    @Test
    void replayUsesTrustedOperatorAndReturnsResolvedState() throws Exception {
        DeadLetterMessage replayed = pending(9001L).replay(2001L, "schema fixed", NOW);
        when(replayUseCase.replay(anyLong(), anyLong(), anyLong(), anyString())).thenReturn(replayed);

        mockMvc.perform(post("/admin/v1/audit/dead-letters/9001/replay")
                        .contentType("application/json")
                        .content("{\"note\":\"schema fixed\"}")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REPLAYED"))
                .andExpect(jsonPath("$.data.resolvedBy").value("2001"));

        verify(replayUseCase).replay(1001L, 9001L, 2001L, "schema fixed");
    }

    @Test
    void replayOfUnknownRecordReturns404() throws Exception {
        when(replayUseCase.replay(anyLong(), anyLong(), anyLong(), any()))
                .thenThrow(new DeadLetterNotFoundException(9001L));

        mockMvc.perform(post("/admin/v1/audit/dead-letters/9001/replay")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("IAM_DEAD_LETTER_NOT_FOUND"));
    }

    @Test
    void discardOfTerminalRecordReturns409() throws Exception {
        when(discardUseCase.discard(anyLong(), anyLong(), anyLong(), any()))
                .thenThrow(new DeadLetterStateException(9001L, DeadLetterStatus.REPLAYED, "discard"));

        mockMvc.perform(post("/admin/v1/audit/dead-letters/9001/discard")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IAM_DEAD_LETTER_CONFLICT"));
    }

    @Test
    void rejectsNonPositiveDeadLetterId() throws Exception {
        mockMvc.perform(post("/admin/v1/audit/dead-letters/0/replay")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IAM_INVALID_REQUEST"));
    }

    @Test
    void platformEndpointsUseSystemTenantScopeForReadReplayAndDiscard() throws Exception {
        DeadLetterMessage pending = pending(9001L);
        when(listUseCase.list(any(DeadLetterQuery.class))).thenReturn(List.of(pending));
        when(listUseCase.get(0L, 9001L)).thenReturn(pending);
        when(replayUseCase.replay(anyLong(), anyLong(), anyLong(), anyString()))
                .thenReturn(pending.replay(2001L, "schema fixed", NOW));
        when(discardUseCase.discard(anyLong(), anyLong(), anyLong(), anyString()))
                .thenReturn(pending.discard(2001L, "not recoverable", NOW));

        mockMvc.perform(get("/admin/v1/audit/platform-dead-letters")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/admin/v1/audit/platform-dead-letters/9001")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isOk());
        mockMvc.perform(post("/admin/v1/audit/platform-dead-letters/9001/replay")
                        .contentType("application/json")
                        .content("{\"note\":\"schema fixed\"}")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isOk());
        mockMvc.perform(post("/admin/v1/audit/platform-dead-letters/9001/discard")
                        .contentType("application/json")
                        .content("{\"note\":\"not recoverable\"}")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isOk());

        ArgumentCaptor<DeadLetterQuery> queryCaptor = ArgumentCaptor.forClass(DeadLetterQuery.class);
        verify(listUseCase).list(queryCaptor.capture());
        assertThat(queryCaptor.getValue().tenantId()).isZero();
        verify(listUseCase).get(0L, 9001L);
        verify(replayUseCase).replay(0L, 9001L, 2001L, "schema fixed");
        verify(discardUseCase).discard(0L, 9001L, 2001L, "not recoverable");
    }

    @Test
    void platformEndpointRequiresDistinctPlatformPermission() throws Exception {
        PermissionDecisionClient decisionClient = Mockito.mock(PermissionDecisionClient.class);
        when(decisionClient.decide(any())).thenReturn(PermissionDecisionClient.Decision.DENY);
        MockMvc securedMvc = MockMvcBuilders
                .standaloneSetup(new DeadLetterController(listUseCase, replayUseCase, discardUseCase))
                .setControllerAdvice(new AuditExceptionHandler())
                .addInterceptors(new PermissionEnforcementInterceptor(decisionClient))
                .build();

        securedMvc.perform(get("/admin/v1/audit/platform-dead-letters")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("IAM_AUTHORIZATION_DENIED"));

        ArgumentCaptor<PermissionCheckCommand> commandCaptor =
                ArgumentCaptor.forClass(PermissionCheckCommand.class);
        verify(decisionClient).decide(commandCaptor.capture());
        assertThat(commandCaptor.getValue().operationCode()).isEqualTo("platform-read");
        assertThat(commandCaptor.getValue().tenantId()).isEqualTo(1001L);
        Mockito.verifyNoInteractions(listUseCase, replayUseCase, discardUseCase);
    }

    private static TrustedRequestContext trustedContext(long tenantId) {
        return new TrustedRequestContext(
                tenantId, 2001L, 3001L, "iam-audit-service", "jti-1", NOW.plusSeconds(30));
    }

    static DeadLetterMessage pending(long id) {
        return new DeadLetterMessage(
                id, 1001L, "iam.audit.auth-login.dlq", "msg-" + id,
                "iam.audit.auth-login", "iam.domain.events", "auth.login.succeeded",
                "auth.login.succeeded", "{\"tenantId\":1001}", "{\"iam-event-type\":\"auth.login.succeeded\"}",
                "rejected", "listener retries exhausted",
                DeadLetterStatus.PENDING, 0, null,
                NOW, NOW, null, null, 0);
    }
}
