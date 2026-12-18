package cc.ivera.iam.workflow.application.service;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.workflow.application.port.out.WorkflowCallbackOutboxRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import cc.ivera.iam.workflow.domain.model.WorkflowCallbackOutbox;
import cc.ivera.iam.workflow.domain.model.WorkflowInstanceStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.Objects;

/**
 * 流程实例状态终结与回调通知：以 Outbox 落库保证不丢事件，并在事务提交后立即派发一次。
 */
public final class WorkflowCallbackNotifier {

    private final WorkflowInstanceExtRepository instanceExtRepository;
    private final WorkflowCallbackOutboxRepository outboxRepository;
    private final DispatchWorkflowCallbackUseCase callbackDispatcher;
    private final PositiveIdGenerator idGenerator;

    public WorkflowCallbackNotifier(
            WorkflowInstanceExtRepository instanceExtRepository,
            WorkflowCallbackOutboxRepository outboxRepository,
            DispatchWorkflowCallbackUseCase callbackDispatcher,
            PositiveIdGenerator idGenerator) {
        this.instanceExtRepository = Objects.requireNonNull(
                instanceExtRepository, "instanceExtRepository must not be null");
        this.outboxRepository = Objects.requireNonNull(
                outboxRepository, "outboxRepository must not be null");
        this.callbackDispatcher = callbackDispatcher;
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator must not be null");
    }

    /**
     * 更新实例终态并通知回调方。
     */
    public void finalizeInstance(
            long tenantId,
            String processInstanceId,
            String businessKey,
            WorkflowInstanceStatus status,
            Long operatorUserId,
            String comment,
            Instant now) {
        instanceExtRepository.updateStatus(tenantId, processInstanceId, status, now);
        notifyStatusChange(tenantId, processInstanceId, businessKey,
                status.name(), operatorUserId, comment, now);
    }

    /**
     * 仅通知回调方，不修改实例状态。
     */
    public void notifyStatusChange(
            long tenantId,
            String processInstanceId,
            String businessKey,
            String status,
            Long operatorUserId,
            String comment,
            Instant now) {
        String idempotencyKey = "wf-cb-" + processInstanceId + "-" + status + "-" + now.toEpochMilli();
        WorkflowCallbackOutbox outbox = new WorkflowCallbackOutbox(
                idGenerator.nextId(),
                tenantId,
                idempotencyKey,
                processInstanceId,
                businessKey,
                status,
                operatorUserId,
                comment,
                "PENDING",
                0,
                now,
                null,
                now,
                now);
        outboxRepository.save(outbox);
        if (callbackDispatcher == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    callbackDispatcher.dispatchSingle(outbox);
                }
            });
        } else {
            callbackDispatcher.dispatchSingle(outbox);
        }
    }
}
