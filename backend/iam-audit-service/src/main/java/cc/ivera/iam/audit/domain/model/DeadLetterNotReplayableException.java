package cc.ivera.iam.audit.domain.model;

/**
 * Raised when an archived dead-letter message lacks the original exchange/routing key
 * needed to re-enter the consumer-visible routing path.
 */
public final class DeadLetterNotReplayableException extends RuntimeException {

    private final long deadLetterId;

    public DeadLetterNotReplayableException(long deadLetterId) {
        super("dead letter " + deadLetterId + " has no original exchange/routing key recorded");
        this.deadLetterId = deadLetterId;
    }

    public long deadLetterId() {
        return deadLetterId;
    }
}
