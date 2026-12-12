package cc.ivera.iam.audit.domain.model;

/** Raised when a terminal dead-letter record receives another manual decision. */
public final class DeadLetterStateException extends RuntimeException {

    private final long deadLetterId;
    private final DeadLetterStatus currentStatus;
    private final String attemptedAction;

    public DeadLetterStateException(long deadLetterId, DeadLetterStatus currentStatus, String attemptedAction) {
        super("dead letter " + deadLetterId + " is already " + currentStatus.code()
                + "; cannot " + attemptedAction);
        this.deadLetterId = deadLetterId;
        this.currentStatus = currentStatus;
        this.attemptedAction = attemptedAction;
    }

    public long deadLetterId() {
        return deadLetterId;
    }

    public DeadLetterStatus currentStatus() {
        return currentStatus;
    }

    public String attemptedAction() {
        return attemptedAction;
    }
}
