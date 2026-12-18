package cc.ivera.iam.auth.interfaces.http;

import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.outbox.model.DeadOutboxRecord;
import cc.ivera.iam.outbox.OutboxAdminRepository;
import cc.ivera.iam.outbox.OutboxBudgetGrantOutcome;
import cc.ivera.iam.outbox.OutboxDiscardOutcome;
import cc.ivera.iam.outbox.OutboxReplayOutcome;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OutboxAdminControllerTest {

    private static final Instant NOW = Instant.parse("2026-12-12T00:00:00Z");
    private static final int DEFAULT_MAX_MANUAL_REPLAYS = 3;

    private OutboxAdminRepository repository;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        repository = Mockito.mock(OutboxAdminRepository.class);
        DefaultListableBeanFactory beanFactory = new DefaultListableBeanFactory();
        beanFactory.registerSingleton("outboxAdminRepository", repository);
        beanFactory.registerSingleton("iamOutboxClock", Clock.fixed(NOW, ZoneOffset.UTC));
        mockMvc = MockMvcBuilders
                .standaloneSetup(new OutboxAdminController(
                        beanFactory.getBeanProvider(OutboxAdminRepository.class),
                        beanFactory.getBeanProvider(Clock.class),
                        beanFactory.getBeanProvider(cc.ivera.iam.outbox.OutboxAdminProperties.class)))
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();
    }

    @Test
    void failsClosedWith503WhenOutboxInfrastructureIsAbsent() throws Exception {
        DefaultListableBeanFactory emptyFactory = new DefaultListableBeanFactory();
        MockMvc withoutInfrastructure = MockMvcBuilders
                .standaloneSetup(new OutboxAdminController(
                        emptyFactory.getBeanProvider(OutboxAdminRepository.class),
                        emptyFactory.getBeanProvider(Clock.class),
                        emptyFactory.getBeanProvider(cc.ivera.iam.outbox.OutboxAdminProperties.class)))
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();

        withoutInfrastructure.perform(get("/admin/v1/auth/outbox-events")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("IAM_OUTBOX_ADMIN_UNAVAILABLE"));
    }

    @Test
    void listsDeadEventsWithDiagnosisAndReplayBudget() throws Exception {
        when(repository.findDead(1001L, 50)).thenReturn(List.of(deadEvent(2)));

        mockMvc.perform(get("/admin/v1/auth/outbox-events")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].eventType").value("auth.session.created"))
                .andExpect(jsonPath("$.data[0].status").value("DEAD"))
                .andExpect(jsonPath("$.data[0].retryCount").value(5))
                .andExpect(jsonPath("$.data[0].manualReplayCount").value(2))
                .andExpect(jsonPath("$.data[0].lastErrorCode").value("MAILBOX_UNREACHABLE"));

        verify(repository).findDead(1001L, 50);
    }

    @Test
    void clampsLimitToUpperBound() throws Exception {
        when(repository.findDead(anyLong(), anyInt())).thenReturn(List.of());

        mockMvc.perform(get("/admin/v1/auth/outbox-events")
                        .param("limit", "5000")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isOk());

        verify(repository).findDead(1001L, 200);
    }

    @Test
    void replaysDeadEventWithConfiguredBudget() throws Exception {
        when(repository.replay(1001L, 9001L, NOW, DEFAULT_MAX_MANUAL_REPLAYS))
                .thenReturn(OutboxReplayOutcome.REPLAYED);
        when(repository.findById(1001L, 9001L)).thenReturn(Optional.of(deadEvent(1)));

        mockMvc.perform(post("/admin/v1/auth/outbox-events/9001/replay")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.eventType").value("auth.session.created"));

        verify(repository).replay(1001L, 9001L, NOW, DEFAULT_MAX_MANUAL_REPLAYS);
    }

    @Test
    void returns404WhenDeadEventIsUnknown() throws Exception {
        when(repository.replay(anyLong(), anyLong(), any(), anyInt()))
                .thenReturn(OutboxReplayOutcome.NOT_FOUND);

        mockMvc.perform(post("/admin/v1/auth/outbox-events/9001/replay")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("IAM_OUTBOX_EVENT_NOT_FOUND"));
    }

    @Test
    void returns409WhenEventIsNotDead() throws Exception {
        when(repository.replay(anyLong(), anyLong(), any(), anyInt()))
                .thenReturn(OutboxReplayOutcome.NOT_DEAD);

        mockMvc.perform(post("/admin/v1/auth/outbox-events/9001/replay")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IAM_OUTBOX_EVENT_NOT_DEAD"));
    }

    @Test
    void returns409WhenManualReplayBudgetIsExhausted() throws Exception {
        when(repository.replay(anyLong(), anyLong(), any(), anyInt()))
                .thenReturn(OutboxReplayOutcome.BUDGET_EXHAUSTED);

        mockMvc.perform(post("/admin/v1/auth/outbox-events/9001/replay")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IAM_OUTBOX_REPLAY_BUDGET_EXHAUSTED"));
    }

    @Test
    void grantsExtraReplayBudgetAndReturnsUpdatedSnapshot() throws Exception {
        when(repository.grantBudget(1001L, 9001L, 2, 20))
                .thenReturn(OutboxBudgetGrantOutcome.GRANTED);
        when(repository.findById(1001L, 9001L)).thenReturn(Optional.of(deadEvent(3)));

        mockMvc.perform(post("/admin/v1/auth/outbox-events/9001/budget-grant")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"grantedReplays\":2,\"reason\":\"下游已恢复\"}")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.manualReplayCount").value(3));

        verify(repository).grantBudget(1001L, 9001L, 2, 20);
    }

    @Test
    void rejectsGrantAbovePerRequestLimit() throws Exception {
        mockMvc.perform(post("/admin/v1/auth/outbox-events/9001/budget-grant")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"grantedReplays\":6,\"reason\":\"下游已恢复\"}")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("IAM_INVALID_REQUEST"));
    }

    @Test
    void returns409WhenGrantWouldExceedTotalCap() throws Exception {
        when(repository.grantBudget(anyLong(), anyLong(), anyInt(), anyInt()))
                .thenReturn(OutboxBudgetGrantOutcome.CAP_EXCEEDED);

        mockMvc.perform(post("/admin/v1/auth/outbox-events/9001/budget-grant")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"grantedReplays\":5,\"reason\":\"下游已恢复\"}")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IAM_OUTBOX_REPLAY_BUDGET_CAP_EXCEEDED"));
    }

    @Test
    void returns409WhenGrantingOnNonDeadEvent() throws Exception {
        when(repository.grantBudget(anyLong(), anyLong(), anyInt(), anyInt()))
                .thenReturn(OutboxBudgetGrantOutcome.NOT_DEAD);

        mockMvc.perform(post("/admin/v1/auth/outbox-events/9001/budget-grant")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"grantedReplays\":1,\"reason\":\"下游已恢复\"}")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IAM_OUTBOX_EVENT_NOT_DEAD"));
    }

    @Test
    void discardsDeadEventIntoTerminalState() throws Exception {
        when(repository.discard(1001L, 9001L)).thenReturn(OutboxDiscardOutcome.DISCARDED);
        when(repository.findById(1001L, 9001L)).thenReturn(Optional.of(deadEvent(20)));

        mockMvc.perform(post("/admin/v1/auth/outbox-events/9001/discard")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"已离线补数\"}")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.manualReplayCount").value(20));

        verify(repository).discard(1001L, 9001L);
    }

    @Test
    void returns409WhenDiscardingNonDeadEvent() throws Exception {
        when(repository.discard(anyLong(), anyLong())).thenReturn(OutboxDiscardOutcome.NOT_DEAD);

        mockMvc.perform(post("/admin/v1/auth/outbox-events/9001/discard")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"已离线补数\"}")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IAM_OUTBOX_EVENT_NOT_DEAD"));
    }

    @Test
    void rejectsCrossTenantSpoofing() throws Exception {
        mockMvc.perform(get("/admin/v1/auth/outbox-events")
                        .header("X-Tenant-Id", "9999")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isForbidden());
    }

    private static TrustedRequestContext trustedContext(long tenantId) {
        return new TrustedRequestContext(
                tenantId, 2001L, 3001L, "iam-auth-service", "jti-1", NOW.plusSeconds(30));
    }

    private static DeadOutboxRecord deadEvent(int manualReplayCount) {
        return new DeadOutboxRecord(
                9001L, 9101L, 1001L, "DEAD", "SESSION", 5001L, 3L,
                "auth.session.created", 1, 5, manualReplayCount, 0,
                "MAILBOX_UNREACHABLE", NOW);
    }
}
