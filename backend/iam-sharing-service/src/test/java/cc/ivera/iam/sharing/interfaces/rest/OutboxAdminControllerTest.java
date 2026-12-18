package cc.ivera.iam.sharing.interfaces.rest;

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
    void listsDeadShareEventsOfTrustedTenant() throws Exception {
        when(repository.findDead(anyLong(), anyInt())).thenReturn(List.of(deadEvent(0)));

        mockMvc.perform(get("/admin/v1/sharing/outbox-events")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].eventType").value("share.acl.changed"))
                .andExpect(jsonPath("$.data[0].manualReplayCount").value(0));

        verify(repository).findDead(1001L, 50);
    }

    @Test
    void replaysDeadShareEvent() throws Exception {
        when(repository.replay(1001L, 9002L, NOW, 3)).thenReturn(OutboxReplayOutcome.REPLAYED);
        when(repository.findById(1001L, 9002L)).thenReturn(Optional.of(deadEvent(1)));

        mockMvc.perform(post("/admin/v1/sharing/outbox-events/9002/replay")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isOk());

        verify(repository).replay(1001L, 9002L, NOW, 3);
    }

    @Test
    void returns409WhenShareEventIsNoLongerDead() throws Exception {
        when(repository.replay(anyLong(), anyLong(), any(), anyInt()))
                .thenReturn(OutboxReplayOutcome.NOT_DEAD);

        mockMvc.perform(post("/admin/v1/sharing/outbox-events/9002/replay")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IAM_OUTBOX_EVENT_NOT_DEAD"));
    }

    @Test
    void returns409WhenShareReplayBudgetIsExhausted() throws Exception {
        when(repository.replay(anyLong(), anyLong(), any(), anyInt()))
                .thenReturn(OutboxReplayOutcome.BUDGET_EXHAUSTED);

        mockMvc.perform(post("/admin/v1/sharing/outbox-events/9002/replay")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IAM_OUTBOX_REPLAY_BUDGET_EXHAUSTED"));
    }

    private static TrustedRequestContext trustedContext(long tenantId) {
        return new TrustedRequestContext(
                tenantId, 2001L, 3001L, "iam-sharing-service", "jti-1", NOW.plusSeconds(30));
    }

    private static DeadOutboxRecord deadEvent(int manualReplayCount) {
        return new DeadOutboxRecord(
                9002L, 9102L, 1001L, "DEAD", "SHARE", 5002L, 2L,
                "share.acl.changed", 1, 5, manualReplayCount, 0,
                "PROJECTION_EPOCH_STALE", NOW);
    }

    @Test
    void grantsExtraReplayBudget() throws Exception {
        when(repository.grantBudget(1001L, 9002L, 1, 20))
                .thenReturn(OutboxBudgetGrantOutcome.GRANTED);
        when(repository.findById(1001L, 9002L)).thenReturn(Optional.of(deadEvent(3)));

        mockMvc.perform(post("/admin/v1/sharing/outbox-events/9002/budget-grant")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"grantedReplays\":1,\"reason\":\"下游已恢复\"}")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.manualReplayCount").value(3));

        verify(repository).grantBudget(1001L, 9002L, 1, 20);
    }

    @Test
    void discardsDeadEvent() throws Exception {
        when(repository.discard(1001L, 9002L)).thenReturn(OutboxDiscardOutcome.DISCARDED);
        when(repository.findById(1001L, 9002L)).thenReturn(Optional.of(deadEvent(20)));

        mockMvc.perform(post("/admin/v1/sharing/outbox-events/9002/discard")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"已离线补数\"}")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, trustedContext(1001L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.manualReplayCount").value(20));

        verify(repository).discard(1001L, 9002L);
    }
}
