package cc.ivera.iam.audit.application.query;

/**
 * Filter for the dead-letter ledger listing endpoint.
 *
 * <p>{@code tenantId = 0} is the platform/operations scope
 * ({@link cc.ivera.iam.audit.domain.model.DeadLetterMessage#SYSTEM_TENANT_ID}); it matches
 * messages that were dead-lettered without an {@code iam-tenant-id} header. Only operators
 * holding the platform-scope permission may query it (DEF-153).</p>
 */
public record DeadLetterQuery(long tenantId, String status, String queueName, int limit) {

    public DeadLetterQuery {
        if (tenantId < 0) {
            throw new IllegalArgumentException("tenantId must be non-negative");
        }
        if (limit < 1 || limit > 200) {
            throw new IllegalArgumentException("limit must be 1..200");
        }
    }
}
