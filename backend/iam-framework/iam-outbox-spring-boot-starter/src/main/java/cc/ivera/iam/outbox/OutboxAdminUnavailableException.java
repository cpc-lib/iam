package cc.ivera.iam.outbox;

/**
 * Raised when the outbox operator console is reachable but the outbox infrastructure
 * (mapper/data source) is not wired in this runtime, so the request fails closed with
 * a 503 instead of a 500.
 */
public final class OutboxAdminUnavailableException extends RuntimeException {

    public OutboxAdminUnavailableException() {
        super("IAM_OUTBOX_ADMIN_UNAVAILABLE");
    }
}
