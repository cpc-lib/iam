package cc.ivera.iam.workflow.infrastructure.persistence;

import cc.ivera.iam.workflow.application.port.out.WorkflowCallbackOutboxRepository;
import cc.ivera.iam.workflow.domain.model.WorkflowCallbackOutbox;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.WorkflowPersistenceMapper;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public final class JdbcWorkflowCallbackOutboxRepository implements WorkflowCallbackOutboxRepository {

    private final WorkflowPersistenceMapper mapper;

    public JdbcWorkflowCallbackOutboxRepository(WorkflowPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public void save(WorkflowCallbackOutbox o) {
        mapper.insertOutbox(
                o.id(), o.tenantId(), o.idempotencyKey(), o.processInstanceId(), o.businessKey(),
                o.finalStatus(), o.finalApproverUserId(), o.finalComment(),
                o.deliveryStatus(), o.retryCount(), o.nextRetryAt(), o.createdAt());
    }

    @Override
    public List<WorkflowCallbackOutbox> findDuePending(Instant now, int limit) {
        return mapper.selectDuePendingOutbox(now, limit).stream()
                .map(r -> new WorkflowCallbackOutbox(
                        r.id(), r.tenantId(), r.idempotencyKey(), r.processInstanceId(), r.businessKey(),
                        r.finalStatus(), r.finalApproverUserId(), r.finalComment(),
                        r.deliveryStatus(), r.retryCount(), r.nextRetryAt(), r.lastError(),
                        r.createdAt(), r.updatedAt()))
                .toList();
    }

    @Override
    public boolean markSent(long id, Instant updatedAt) {
        return mapper.markOutboxSent(id, updatedAt) == 1;
    }

    @Override
    public boolean markRetryFailed(long id, int retryCount, Instant nextRetryAt, String deliveryStatus, String lastError, Instant updatedAt) {
        return mapper.markOutboxRetryFailed(id, retryCount, nextRetryAt, deliveryStatus, lastError, updatedAt) == 1;
    }

    @Override
    public List<WorkflowCallbackOutbox> findDeadLetter(long tenantId, int limit) {
        return mapper.selectDeadLetterOutbox(tenantId, limit).stream()
                .map(r -> new WorkflowCallbackOutbox(
                        r.id(), r.tenantId(), r.idempotencyKey(), r.processInstanceId(), r.businessKey(),
                        r.finalStatus(), r.finalApproverUserId(), r.finalComment(),
                        r.deliveryStatus(), r.retryCount(), r.nextRetryAt(), r.lastError(),
                        r.createdAt(), r.updatedAt()))
                .toList();
    }

    @Override
    public boolean replayDeadLetter(long id, long tenantId, Instant now) {
        return mapper.replayDeadLetterOutbox(id, tenantId, now) == 1;
    }

    @Override
    public boolean discardDeadLetter(long id, long tenantId, Instant now) {
        return mapper.discardDeadLetterOutbox(id, tenantId, now) == 1;
    }
}
