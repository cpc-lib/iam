package cc.ivera.iam.workflow.application.port.out;

import cc.ivera.iam.workflow.domain.model.WorkflowCallbackOutbox;

import java.time.Instant;
import java.util.List;

public interface WorkflowCallbackOutboxRepository {

    void save(WorkflowCallbackOutbox outbox);

    List<WorkflowCallbackOutbox> findDuePending(Instant now, int limit);

    boolean markSent(long id, Instant updatedAt);

    boolean markRetryFailed(long id, int retryCount, Instant nextRetryAt, String deliveryStatus, String lastError, Instant updatedAt);

    /** DEF-171：列出某租户进入死信（DEAD_LETTER）的回调事件。 */
    List<WorkflowCallbackOutbox> findDeadLetter(long tenantId, int limit);

    /** DEF-171：把死信事件置回 PENDING 并清零重试计数，返回是否命中。 */
    boolean replayDeadLetter(long id, long tenantId, Instant now);

    /** DEF-171：把死信事件置为终态 DISCARDED（不删行、留审计），返回是否命中。 */
    boolean discardDeadLetter(long id, long tenantId, Instant now);
}
