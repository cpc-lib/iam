package cc.ivera.iam.workflow.infrastructure.flowable;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.workflow.application.port.out.WorkflowActionLogRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowCallbackOutboxRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import cc.ivera.iam.workflow.domain.model.WorkflowActionLog;
import cc.ivera.iam.workflow.domain.model.WorkflowCallbackOutbox;
import cc.ivera.iam.workflow.domain.model.WorkflowInstanceStatus;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * Controlled Spring bean ("iamTimeoutDelegate") invoked by BPMN BoundaryTimerEvent service tasks.
 */
public class FlowableTimeoutDelegate implements JavaDelegate {

    private final WorkflowActionLogRepository actionLogRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final WorkflowInstanceExtRepository instanceExtRepository;
    private final WorkflowCallbackOutboxRepository outboxRepository;

    public FlowableTimeoutDelegate(
            WorkflowActionLogRepository actionLogRepository,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this(actionLogRepository, idGenerator, clock, null, null);
    }

    public FlowableTimeoutDelegate(
            WorkflowActionLogRepository actionLogRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            WorkflowInstanceExtRepository instanceExtRepository,
            WorkflowCallbackOutboxRepository outboxRepository) {
        this.actionLogRepository = Objects.requireNonNull(actionLogRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.instanceExtRepository = instanceExtRepository;
        this.outboxRepository = outboxRepository;
    }

    @Override
    public void execute(DelegateExecution execution) {
        long tenantId = toLong(execution.getVariable("tenantId"), 0L);
        String businessKey = String.valueOf(execution.getVariable("businessKey"));
        String activityId = execution.getCurrentActivityId();
        String timeoutMode = String.valueOf(execution.getVariable("timeoutAction"));
        boolean autoReject = "AUTO_REJECT".equalsIgnoreCase(timeoutMode);
        Instant now = clock.instant();

        if (autoReject) {
            execution.setVariable("decision", "REJECTED");
            execution.setVariable("approved", Boolean.FALSE);
            execution.setVariable("rejected", Boolean.TRUE);
        }

        if (tenantId > 0) {
            String comment = autoReject ? "节点审批超时，按 Fail-Closed 自动驳回" : "节点审批超时，触发催办提醒";
            actionLogRepository.save(new WorkflowActionLog(
                    idGenerator.nextId(),
                    tenantId,
                    execution.getProcessInstanceId(),
                    businessKey,
                    null,
                    activityId,
                    autoReject ? "超时自动驳回" : "超时催办",
                    autoReject ? "TIMEOUT_REJECT" : "TIMEOUT_REMIND",
                    1L,
                    null,
                    comment,
                    null,
                    now));
            if (autoReject) {
                if (instanceExtRepository != null) {
                    instanceExtRepository.updateStatus(
                            tenantId, execution.getProcessInstanceId(), WorkflowInstanceStatus.REJECTED, now);
                }
                if (outboxRepository != null) {
                    String idempotencyKey = "wf-cb-" + execution.getProcessInstanceId()
                            + "-REJECTED-" + now.toEpochMilli();
                    outboxRepository.save(new WorkflowCallbackOutbox(
                            idGenerator.nextId(),
                            tenantId,
                            idempotencyKey,
                            execution.getProcessInstanceId(),
                            businessKey,
                            WorkflowInstanceStatus.REJECTED.name(),
                            1L,
                            comment,
                            "PENDING",
                            0,
                            now,
                            null,
                            now,
                            now));
                }
            }
        }
    }

    private static long toLong(Object val, long fallback) {
        if (val instanceof Number n) {
            return n.longValue();
        }
        return fallback;
    }
}
