package cc.ivera.iam.outbox;

/**
 * Result of an operator request to grant extra manual replay budget to one dead event.
 */
public enum OutboxBudgetGrantOutcome {

    /** Extra budget has been added to the event. */
    GRANTED,

    /** No such event for this tenant. */
    NOT_FOUND,

    /** Event exists but is not {@code DEAD}; granting budget would be meaningless. */
    NOT_DEAD,

    /** Granting would exceed {@code maxTotalGrantedBudget} for this event. */
    CAP_EXCEEDED
}
