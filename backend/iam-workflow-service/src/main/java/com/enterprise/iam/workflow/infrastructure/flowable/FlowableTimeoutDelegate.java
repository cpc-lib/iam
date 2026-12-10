package com.enterprise.iam.workflow.infrastructure.flowable;

import com.enterprise.iam.workflow.application.port.out.PositiveIdGenerator;
import com.enterprise.iam.workflow.application.port.out.WorkflowActionLogRepository;
import com.enterprise.iam.workflow.domain.model.WorkflowActionLog;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;

import java.time.Clock;
import java.util.Objects;

/**
 * Controlled Spring bean ("iamTimeoutDelegate") invoked by BPMN BoundaryTimerEvent service tasks.
 */
public class FlowableTimeoutDelegate implements JavaDelegate {

    private final WorkflowActionLogRepository actionLogRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;

    public FlowableTimeoutDelegate(
            WorkflowActionLogRepository actionLogRepository,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this.actionLogRepository = Objects.requireNonNull(actionLogRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public void execute(DelegateExecution execution) {
        long tenantId = toLong(execution.getVariable("tenantId"), 0L);
        String businessKey = String.valueOf(execution.getVariable("businessKey"));
        String activityId = execution.getCurrentActivityId();
        String timeoutMode = String.valueOf(execution.getVariable("timeoutAction"));
        boolean autoReject = "AUTO_REJECT".equalsIgnoreCase(timeoutMode);

        if (autoReject) {
            execution.setVariable("decision", "REJECTED");
            execution.setVariable("approved", Boolean.FALSE);
            execution.setVariable("rejected", Boolean.TRUE);
        }

        if (tenantId > 0) {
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
                    autoReject ? "节点审批超时，按 Fail-Closed 自动驳回" : "节点审批超时，触发催办提醒",
                    null,
                    clock.instant()));
        }
    }

    private static long toLong(Object val, long fallback) {
        if (val instanceof Number n) {
            return n.longValue();
        }
        return fallback;
    }
}
