package cc.ivera.iam.audit.domain.model;

/**
 * Raised when a replay cannot be handed to the broker (messaging disabled for this
 * service, or the original exchange is unreachable). The ledger entry stays
 * {@code PENDING} so the operation can be retried once the broker is back.
 */
public final class DeadLetterReplayUnavailableException extends RuntimeException {

    public DeadLetterReplayUnavailableException(String message) {
        super(message);
    }

    public DeadLetterReplayUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
