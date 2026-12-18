package cc.ivera.iam.outbox;

import cc.ivera.iam.outbox.model.DeadOutboxRecord;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Operator-facing port for the outbox dead-letter queue.
 *
 * <p>Only {@code DEAD} events can be replayed: {@code PENDING}/{@code CLAIMED} rows are
 * owned by the relay, and forcing them would race the claim lease. A replay resets the
 * retry budget exactly once per call and is bounded by {@code maxManualReplays}.</p>
 */
public interface OutboxAdminRepository {

    /** Dead events of one tenant, newest first. */
    List<DeadOutboxRecord> findDead(long tenantId, int limit);

    /** Any event of one tenant regardless of status (used to distinguish 404 from 409). */
    Optional<DeadOutboxRecord> findById(long tenantId, long id);

    /**
     * Compare-and-set {@code DEAD -> PENDING} with the manual replay budget applied.
     *
     * @param maxManualReplays base replay budget; the per-event operator grant
     *                         ({@code manual_replay_budget}) is added on top
     */
    OutboxReplayOutcome replay(long tenantId, long id, Instant now, int maxManualReplays);

    /**
     * Adds extra manual replay budget to one dead event.
     *
     * <p>This is the audited alternative to a DBA resetting {@code manual_replay_count}:
     * the counter itself is never cleared, the granted amount is bounded per request and
     * in total, and only {@code DEAD} events accept a grant.</p>
     */
    OutboxBudgetGrantOutcome grantBudget(long tenantId, long id, int grantedReplays,
                                         int maxTotalGrantedBudget);

    /**
     * Moves a {@code DEAD} event to the terminal {@code DISCARDED} state.
     *
     * <p>This is the last-resort exit used when replaying can no longer repair the event
     * (granted budget exhausted and the root cause is unrecoverable). The row is kept for
     * audit and the business side must compensate manually.</p>
     */
    OutboxDiscardOutcome discard(long tenantId, long id);
}
