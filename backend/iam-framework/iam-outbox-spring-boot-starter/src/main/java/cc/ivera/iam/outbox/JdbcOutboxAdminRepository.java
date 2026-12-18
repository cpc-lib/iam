package cc.ivera.iam.outbox;

import cc.ivera.iam.outbox.mapper.OutboxPersistenceMapper;

import cc.ivera.iam.outbox.model.DeadOutboxRecord;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** MyBatis-backed outbox operator repository. Tenant scoping is mandatory (Fail-Closed). */
public final class JdbcOutboxAdminRepository implements OutboxAdminRepository {

    private static final int MAX_LIMIT = 200;

    private final OutboxPersistenceMapper mapper;

    public JdbcOutboxAdminRepository(OutboxPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
    }

    @Override
    public List<DeadOutboxRecord> findDead(long tenantId, int limit) {
        requirePositive(tenantId, "tenantId");
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new IllegalArgumentException("limit must be 1.." + MAX_LIMIT);
        }
        List<DeadOutboxRecord> rows = mapper.selectDeadByTenant(tenantId, limit);
        return rows == null ? List.of() : List.copyOf(rows);
    }

    @Override
    public Optional<DeadOutboxRecord> findById(long tenantId, long id) {
        requirePositive(tenantId, "tenantId");
        requirePositive(id, "id");
        return Optional.ofNullable(mapper.selectByIdForTenant(tenantId, id));
    }

    @Override
    public OutboxReplayOutcome replay(long tenantId, long id, Instant now, int maxManualReplays) {
        requirePositive(tenantId, "tenantId");
        requirePositive(id, "id");
        Objects.requireNonNull(now, "now must not be null");
        if (maxManualReplays < 1) {
            throw new IllegalArgumentException("maxManualReplays must be positive");
        }

        Optional<DeadOutboxRecord> found = findById(tenantId, id);
        if (found.isEmpty()) {
            return OutboxReplayOutcome.NOT_FOUND;
        }
        DeadOutboxRecord record = found.get();
        if (!record.isDead()) {
            // PENDING/CLAIMED belong to the relay; forcing them would race the claim lease.
            return OutboxReplayOutcome.NOT_DEAD;
        }
        int replayCap = record.replayCap(maxManualReplays);
        if (record.manualReplayCount() >= replayCap) {
            return OutboxReplayOutcome.BUDGET_EXHAUSTED;
        }
        boolean updated = mapper.replayDead(tenantId, id, now, replayCap) == 1;
        return updated ? OutboxReplayOutcome.REPLAYED : OutboxReplayOutcome.NOT_DEAD;
    }

    @Override
    public OutboxBudgetGrantOutcome grantBudget(long tenantId, long id, int grantedReplays,
                                                int maxTotalGrantedBudget) {
        requirePositive(tenantId, "tenantId");
        requirePositive(id, "id");
        if (grantedReplays < 1) {
            throw new IllegalArgumentException("grantedReplays must be positive");
        }
        if (maxTotalGrantedBudget < 1) {
            throw new IllegalArgumentException("maxTotalGrantedBudget must be positive");
        }

        Optional<DeadOutboxRecord> found = findById(tenantId, id);
        if (found.isEmpty()) {
            return OutboxBudgetGrantOutcome.NOT_FOUND;
        }
        DeadOutboxRecord record = found.get();
        if (!record.isDead()) {
            return OutboxBudgetGrantOutcome.NOT_DEAD;
        }
        if (record.manualReplayBudget() + grantedReplays > maxTotalGrantedBudget) {
            return OutboxBudgetGrantOutcome.CAP_EXCEEDED;
        }
        boolean updated = mapper.grantReplayBudget(
                tenantId, id, grantedReplays, maxTotalGrantedBudget) == 1;
        return updated ? OutboxBudgetGrantOutcome.GRANTED : OutboxBudgetGrantOutcome.NOT_DEAD;
    }

    @Override
    public OutboxDiscardOutcome discard(long tenantId, long id) {
        requirePositive(tenantId, "tenantId");
        requirePositive(id, "id");

        Optional<DeadOutboxRecord> found = findById(tenantId, id);
        if (found.isEmpty()) {
            return OutboxDiscardOutcome.NOT_FOUND;
        }
        if (!found.get().isDead()) {
            return OutboxDiscardOutcome.NOT_DEAD;
        }
        boolean updated = mapper.discardDead(tenantId, id) == 1;
        return updated ? OutboxDiscardOutcome.DISCARDED : OutboxDiscardOutcome.NOT_DEAD;
    }

    private static void requirePositive(long value, String field) {        if (value <= 0) {
            throw new IllegalArgumentException(field + " must be positive");
        }
    }
}
