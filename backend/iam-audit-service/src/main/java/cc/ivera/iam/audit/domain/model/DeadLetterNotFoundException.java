package cc.ivera.iam.audit.domain.model;

/** Raised when a dead-letter record is absent or not visible inside the trusted tenant. */
public final class DeadLetterNotFoundException extends RuntimeException {

    private final long deadLetterId;

    public DeadLetterNotFoundException(long deadLetterId) {
        super("dead letter " + deadLetterId + " was not found");
        this.deadLetterId = deadLetterId;
    }

    public long deadLetterId() {
        return deadLetterId;
    }
}
