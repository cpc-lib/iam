package cc.ivera.iam.audit.application.port.out;

import cc.ivera.iam.audit.domain.model.DeadLetterMessage;
import cc.ivera.iam.audit.application.query.DeadLetterQuery;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Outbound port for the durable dead-letter ledger. */
public interface DeadLetterRepository {

    /**
     * Appends a message to the ledger. Duplicate deliveries of the same broker
     * message are ignored and reported via {@code false}.
     */
    boolean append(DeadLetterMessage message);

    /** Loads a record scoped to the trusted tenant (or global records without tenant). */
    Optional<DeadLetterMessage> findById(long tenantId, long deadLetterId);

    List<DeadLetterMessage> findByCriteria(DeadLetterQuery query);

    /**
     * Compare-and-set transition to a terminal status. Returns {@code false} when the
     * row was concurrently resolved or no longer pending.
     */
    boolean resolve(DeadLetterMessage resolved);

    /** Deletes already resolved records older than the retention cutoff. */
    int deleteResolvedBefore(Instant cutoff, int limit);
}
