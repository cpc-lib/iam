package cc.ivera.iam.workflow.application.port.out;

import cc.ivera.iam.workflow.domain.model.WorkflowCallbackOutbox;

import java.time.Instant;
import java.util.List;

public interface WorkflowCallbackOutboxRepository {

    void save(WorkflowCallbackOutbox outbox);

    List<WorkflowCallbackOutbox> findDuePending(Instant now, int limit);

    boolean markSent(long id, Instant updatedAt);

    boolean markRetryFailed(long id, int retryCount, Instant nextRetryAt, String deliveryStatus, String lastError, Instant updatedAt);
}
