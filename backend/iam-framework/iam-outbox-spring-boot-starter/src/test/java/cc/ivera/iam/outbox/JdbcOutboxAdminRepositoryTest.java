package cc.ivera.iam.outbox;

import cc.ivera.iam.outbox.mapper.OutboxPersistenceMapper;
import cc.ivera.iam.outbox.model.DeadOutboxRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JdbcOutboxAdminRepositoryTest {

    private static final Instant NOW = Instant.parse("2026-12-12T00:00:00Z");

    private OutboxPersistenceMapper mapper;
    private JdbcOutboxAdminRepository repository;

    @BeforeEach
    void setUp() {
        mapper = Mockito.mock(OutboxPersistenceMapper.class);
        repository = new JdbcOutboxAdminRepository(mapper);
    }

    @Test
    void listsDeadEventsOfTheTenant() {
        when(mapper.selectDeadByTenant(1001L, 50)).thenReturn(List.of(deadRecord(0)));

        List<DeadOutboxRecord> events = repository.findDead(1001L, 50);

        assertThat(events).hasSize(1);
        assertThat(events.get(0).eventType()).isEqualTo("auth.session.created");
        assertThat(events.get(0).lastErrorCode()).isEqualTo("MAILBOX_UNREACHABLE");
    }

    @Test
    void returnsEmptyListWhenMapperYieldsNothing() {
        when(mapper.selectDeadByTenant(anyLong(), anyInt())).thenReturn(List.of());

        assertThat(repository.findDead(1001L, 10)).isEmpty();
    }

    @Test
    void rejectsOutOfRangeLimitAndNonPositiveTenant() {
        assertThatThrownBy(() -> repository.findDead(1001L, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> repository.findDead(1001L, 201))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> repository.findDead(0L, 10))
                .isInstanceOf(IllegalArgumentException.class);
        verify(mapper, never()).selectDeadByTenant(anyLong(), anyInt());
    }

    @Test
    void replaysDeadEventAndConsumesOneReplaySlot() {
        when(mapper.selectByIdForTenant(1001L, 9001L)).thenReturn(deadRecord(0));
        when(mapper.replayDead(1001L, 9001L, NOW, 3)).thenReturn(1);

        assertThat(repository.replay(1001L, 9001L, NOW, 3)).isEqualTo(OutboxReplayOutcome.REPLAYED);
        verify(mapper).replayDead(1001L, 9001L, NOW, 3);
    }

    @Test
    void reportsNotFoundForUnknownEvent() {
        when(mapper.selectByIdForTenant(1001L, 9001L)).thenReturn(null);

        assertThat(repository.replay(1001L, 9001L, NOW, 3)).isEqualTo(OutboxReplayOutcome.NOT_FOUND);
        verify(mapper, never()).replayDead(anyLong(), anyLong(), any(), anyInt());
    }

    @Test
    void refusesToForceInFlightEvent() {
        when(mapper.selectByIdForTenant(1001L, 9001L)).thenReturn(recordWithStatus("CLAIMED", 0));

        assertThat(repository.replay(1001L, 9001L, NOW, 3)).isEqualTo(OutboxReplayOutcome.NOT_DEAD);
        verify(mapper, never()).replayDead(anyLong(), anyLong(), any(), anyInt());
    }

    @Test
    void refusesReplayWhenManualReplayBudgetIsExhausted() {
        when(mapper.selectByIdForTenant(1001L, 9001L)).thenReturn(deadRecord(3));

        assertThat(repository.replay(1001L, 9001L, NOW, 3))
                .isEqualTo(OutboxReplayOutcome.BUDGET_EXHAUSTED);
        verify(mapper, never()).replayDead(anyLong(), anyLong(), any(), anyInt());
    }

    @Test
    void reportsNotDeadWhenCompareAndSetLosesTheRace() {
        when(mapper.selectByIdForTenant(1001L, 9001L)).thenReturn(deadRecord(0));
        when(mapper.replayDead(1001L, 9001L, NOW, 3)).thenReturn(0);

        assertThat(repository.replay(1001L, 9001L, NOW, 3)).isEqualTo(OutboxReplayOutcome.NOT_DEAD);
    }

    @Test
    void hidesEventOfAnotherTenant() {
        when(mapper.selectByIdForTenant(1001L, 9001L)).thenReturn(null);

        assertThat(repository.findById(1001L, 9001L)).isEqualTo(Optional.empty());
    }

    @Test
    void requiresPositiveTimestampAndBudget() {
        assertThatThrownBy(() -> repository.replay(1001L, 9001L, null, 3))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> repository.replay(1001L, 9001L, NOW, 0))
                .isInstanceOf(IllegalArgumentException.class);
        verify(mapper, never()).replayDead(anyLong(), anyLong(), any(), anyInt());
    }

    @Test
    void grantsExtraReplayBudgetOnDeadEvent() {
        when(mapper.selectByIdForTenant(1001L, 9001L)).thenReturn(deadRecord(3, 0));
        when(mapper.grantReplayBudget(1001L, 9001L, 2, 20)).thenReturn(1);

        assertThat(repository.grantBudget(1001L, 9001L, 2, 20))
                .isEqualTo(OutboxBudgetGrantOutcome.GRANTED);
    }

    @Test
    void refusesGrantWhenTotalGrantedBudgetWouldBeExceeded() {
        when(mapper.selectByIdForTenant(1001L, 9001L)).thenReturn(deadRecord(3, 19));

        assertThat(repository.grantBudget(1001L, 9001L, 2, 20))
                .isEqualTo(OutboxBudgetGrantOutcome.CAP_EXCEEDED);
        verify(mapper, never()).grantReplayBudget(anyLong(), anyLong(), anyInt(), anyInt());
    }

    @Test
    void refusesGrantOnMissingOrInFlightEvent() {
        when(mapper.selectByIdForTenant(1001L, 9001L)).thenReturn(null);

        assertThat(repository.grantBudget(1001L, 9001L, 1, 20))
                .isEqualTo(OutboxBudgetGrantOutcome.NOT_FOUND);

        when(mapper.selectByIdForTenant(1001L, 9001L)).thenReturn(recordWithStatus("CLAIMED", 3));

        assertThat(repository.grantBudget(1001L, 9001L, 1, 20))
                .isEqualTo(OutboxBudgetGrantOutcome.NOT_DEAD);
    }

    @Test
    void reportsNotDeadWhenGrantLosesTheRace() {
        when(mapper.selectByIdForTenant(1001L, 9001L)).thenReturn(deadRecord(3, 0));
        when(mapper.grantReplayBudget(1001L, 9001L, 1, 20)).thenReturn(0);

        assertThat(repository.grantBudget(1001L, 9001L, 1, 20))
                .isEqualTo(OutboxBudgetGrantOutcome.NOT_DEAD);
    }

    @Test
    void grantedBudgetRaisesTheEffectiveReplayCap() {
        // 基础预算 3 已耗尽，但运维追加了 2 次额度，故有效上限为 5，仍可重投一次。
        when(mapper.selectByIdForTenant(1001L, 9001L)).thenReturn(deadRecord(3, 2));
        when(mapper.replayDead(1001L, 9001L, NOW, 5)).thenReturn(1);

        assertThat(repository.replay(1001L, 9001L, NOW, 3)).isEqualTo(OutboxReplayOutcome.REPLAYED);
    }

    @Test
    void discardsDeadEventIntoTerminalState() {
        when(mapper.selectByIdForTenant(1001L, 9001L)).thenReturn(deadRecord(20, 20));
        when(mapper.discardDead(1001L, 9001L)).thenReturn(1);

        assertThat(repository.discard(1001L, 9001L)).isEqualTo(OutboxDiscardOutcome.DISCARDED);
    }

    @Test
    void refusesDiscardOfMissingOrInFlightEvent() {
        when(mapper.selectByIdForTenant(1001L, 9001L)).thenReturn(null);

        assertThat(repository.discard(1001L, 9001L)).isEqualTo(OutboxDiscardOutcome.NOT_FOUND);

        when(mapper.selectByIdForTenant(1001L, 9001L)).thenReturn(recordWithStatus("PENDING", 0));

        assertThat(repository.discard(1001L, 9001L)).isEqualTo(OutboxDiscardOutcome.NOT_DEAD);
        verify(mapper, never()).discardDead(anyLong(), anyLong());
    }

    @Test
    void reportsNotDeadWhenDiscardLosesTheRace() {
        when(mapper.selectByIdForTenant(1001L, 9001L)).thenReturn(deadRecord(20, 20));
        when(mapper.discardDead(1001L, 9001L)).thenReturn(0);

        assertThat(repository.discard(1001L, 9001L)).isEqualTo(OutboxDiscardOutcome.NOT_DEAD);
    }

    static DeadOutboxRecord deadRecord(int manualReplayCount) {
        return deadRecord(manualReplayCount, 0);
    }

    static DeadOutboxRecord deadRecord(int manualReplayCount, int manualReplayBudget) {
        return new DeadOutboxRecord(
                9001L, 9101L, 1001L, "DEAD", "SESSION", 5001L, 3L,
                "auth.session.created", 1, 5, manualReplayCount, manualReplayBudget,
                "MAILBOX_UNREACHABLE", NOW);
    }

    private static DeadOutboxRecord recordWithStatus(String status, int manualReplayCount) {
        return new DeadOutboxRecord(
                9001L, 9101L, 1001L, status, "SESSION", 5001L, 3L,
                "auth.session.created", 1, 5, manualReplayCount, 0, null, NOW);
    }
}
