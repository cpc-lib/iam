package cc.ivera.iam.outbox.model;

import java.time.Instant;

/**
 * Row model of the operator-facing view of {@code sys_outbox_event}.
 *
 * <p>Unlike {@link OutboxEvent} (relay domain event) this carries the failure diagnosis
 * ({@code lastErrorCode}) and the manual replay budget ({@code manualReplayCount}), which
 * are exactly the two facts an operator needs before deciding to replay a dead event.</p>
 */
public record DeadOutboxRecord(
        long id,
        long eventId,
        long tenantId,
        String eventStatus,
        String aggregateType,
        long aggregateId,
        long aggregateVersion,
        String eventType,
        int schemaVersion,
        int retryCount,
        int manualReplayCount,
        int manualReplayBudget,
        String lastErrorCode,
        Instant createdAt) {

    public boolean isDead() {
        return "DEAD".equals(eventStatus);
    }

    /** Effective replay cap: base budget plus operator-granted extra budget. */
    public int replayCap(int baseMaxManualReplays) {
        return baseMaxManualReplays + manualReplayBudget;
    }
}
