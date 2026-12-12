package cc.ivera.iam.outbox;

/**
 * Outcome of a manual replay attempt. The explicit outcomes exist so callers can map
 * each case to a distinct HTTP status instead of collapsing "missing", "in flight" and
 * "budget exhausted" into one opaque failure.
 */
public enum OutboxReplayOutcome {

    /** {@code DEAD -> PENDING} transition succeeded; the relay will retry the event. */
    REPLAYED,

    /** No such event inside the trusted tenant. */
    NOT_FOUND,

    /** The event exists but is not {@code DEAD} (in flight or already published). */
    NOT_DEAD,

    /** The manual replay budget for this event is exhausted; the root cause must be fixed. */
    BUDGET_EXHAUSTED
}
