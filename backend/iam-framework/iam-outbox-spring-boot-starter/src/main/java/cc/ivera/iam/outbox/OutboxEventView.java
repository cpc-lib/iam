package cc.ivera.iam.outbox;

import cc.ivera.iam.outbox.model.DeadOutboxRecord;
import java.time.Instant;

/**
 * Read model of a dead outbox event exposed by the admin endpoints.
 *
 * <p>64-bit identifiers are plain {@code long} so the services' global JSON module
 * serializes them as decimal strings (SPEC 47 §9.1), while {@code schemaVersion},
 * {@code retryCount}, {@code aggregateVersion} and {@code manualReplayCount} stay JSON
 * numbers as counters/versions must.</p>
 *
 * <p>{@code lastErrorCode} and {@code manualReplayCount} are exposed on purpose: an
 * operator must see why the event died and how many manual replays it already consumed
 * before deciding to replay it again.</p>
 */
public record OutboxEventView(
        long id,
        long eventId,
        long tenantId,
        long aggregateId,
        long aggregateVersion,
        int schemaVersion,
        int retryCount,
        int manualReplayCount,
        int manualReplayBudget,
        String status,
        String aggregateType,
        String eventType,
        String lastErrorCode,
        Instant createdAt) {

    public static OutboxEventView from(DeadOutboxRecord record) {
        return new OutboxEventView(
                record.id(),
                record.eventId(),
                record.tenantId(),
                record.aggregateId(),
                record.aggregateVersion(),
                record.schemaVersion(),
                record.retryCount(),
                record.manualReplayCount(),
                record.manualReplayBudget(),
                record.eventStatus(),
                record.aggregateType(),
                record.eventType(),
                record.lastErrorCode(),
                record.createdAt());
    }
}
