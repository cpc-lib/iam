package cc.ivera.iam.workflow.application.service;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort;
import cc.ivera.iam.workflow.application.port.out.WorkflowActionLogRepository;
import cc.ivera.iam.workflow.domain.model.WorkflowActionLog;

import java.time.Instant;
import java.util.Objects;

/**
 * 审批动作审计日志记录：任务动作携带任务上下文，申请人动作（重提/撤回）不走任务上下文。
 */
public final class WorkflowActionLogRecorder {

    private final WorkflowActionLogRepository actionLogRepository;
    private final PositiveIdGenerator idGenerator;

    public WorkflowActionLogRecorder(
            WorkflowActionLogRepository actionLogRepository,
            PositiveIdGenerator idGenerator) {
        this.actionLogRepository = Objects.requireNonNull(
                actionLogRepository, "actionLogRepository must not be null");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator must not be null");
    }

    public void recordTaskAction(
            long tenantId,
            FlowableEnginePort.TaskContext ctx,
            String taskId,
            String actionType,
            long operatorUserId,
            Long targetUserId,
            String comment,
            String detail,
            Instant now) {
        actionLogRepository.save(new WorkflowActionLog(
                idGenerator.nextId(),
                tenantId,
                ctx.processInstanceId(),
                ctx.businessKey(),
                taskId,
                ctx.activityId(),
                ctx.activityName(),
                actionType,
                operatorUserId,
                targetUserId,
                comment,
                detail,
                now));
    }

    public void recordApplicantAction(
            long tenantId,
            String processInstanceId,
            String businessKey,
            String activityId,
            String activityName,
            String actionType,
            long operatorUserId,
            String comment,
            Instant now) {
        actionLogRepository.save(new WorkflowActionLog(
                idGenerator.nextId(),
                tenantId,
                processInstanceId,
                businessKey,
                null,
                activityId,
                activityName,
                actionType,
                operatorUserId,
                null,
                comment,
                null,
                now));
    }
}
