package cc.ivera.iam.audit.application.query;

/** Filter for the dead-letter ledger listing endpoint. */
public record DeadLetterQuery(long tenantId, String status, String queueName, int limit) {

    public DeadLetterQuery {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        if (limit < 1 || limit > 200) {
            throw new IllegalArgumentException("limit must be 1..200");
        }
    }
}
