package cc.ivera.iam.outbox;

/**
 * Result of an operator request to give up a dead outbox event.
 *
 * <p>{@code DISCARDED} is the last-resort exit: the event can no longer be repaired by
 * replaying it, so it is moved to a terminal state and the business-side compensation is
 * handled manually. It is deliberately not a delete: the row stays for audit.</p>
 */
public enum OutboxDiscardOutcome {

    /** Event has been moved to the terminal {@code DISCARDED} state. */
    DISCARDED,

    /** No such event for this tenant. */
    NOT_FOUND,

    /** Event exists but is not {@code DEAD}; only dead events can be discarded. */
    NOT_DEAD
}
