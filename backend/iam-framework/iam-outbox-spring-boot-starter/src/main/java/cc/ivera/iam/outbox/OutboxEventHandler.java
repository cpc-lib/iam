package cc.ivera.iam.outbox;

import cc.ivera.iam.outbox.model.OutboxEvent;

public interface OutboxEventHandler {

    String eventType();

    int schemaVersion();

    /** Must be idempotent because delivery is intentionally at least once. */
    void handle(OutboxEvent event);
}
