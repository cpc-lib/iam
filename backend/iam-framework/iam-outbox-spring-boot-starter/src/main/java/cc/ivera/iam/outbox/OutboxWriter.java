package cc.ivera.iam.outbox;

import cc.ivera.iam.outbox.model.OutboxEventToAppend;

@FunctionalInterface
public interface OutboxWriter {

    /** Must join an already-active write transaction; it never starts one. */
    void append(OutboxEventToAppend event);
}
