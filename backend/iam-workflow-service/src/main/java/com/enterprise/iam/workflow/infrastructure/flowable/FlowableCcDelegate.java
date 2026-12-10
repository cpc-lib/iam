package com.enterprise.iam.workflow.infrastructure.flowable;

import com.enterprise.iam.workflow.application.port.out.PositiveIdGenerator;
import com.enterprise.iam.workflow.application.port.out.WorkflowActionLogRepository;
import com.enterprise.iam.workflow.application.port.out.WorkflowCcRepository;
import com.enterprise.iam.workflow.domain.model.ApprovalNodeExtension;
import com.enterprise.iam.workflow.domain.model.WorkflowActionLog;
import com.enterprise.iam.workflow.domain.model.WorkflowCcRecord;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.delegate.DelegateExecution;
import org.flowable.engine.delegate.JavaDelegate;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;

/**
 * Controlled Spring bean ("iamCcDelegate") for BPMN CC service tasks and node-completion CC notifications.
 */
public class FlowableCcDelegate implements JavaDelegate {

    private final RepositoryService repositoryService;
    private final FlowableAssigneeResolverBean assigneeResolver;
    private final WorkflowCcRepository ccRepository;
    private final WorkflowActionLogRepository actionLogRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;

    public FlowableCcDelegate(
            RepositoryService repositoryService,
            FlowableAssigneeResolverBean assigneeResolver,
            WorkflowCcRepository ccRepository,
            WorkflowActionLogRepository actionLogRepository,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this.repositoryService = Objects.requireNonNull(repositoryService);
        this.assigneeResolver = Objects.requireNonNull(assigneeResolver);
        this.ccRepository = Objects.requireNonNull(ccRepository);
        this.actionLogRepository = Objects.requireNonNull(actionLogRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    public void execute(DelegateExecution execution) {
        String activityId = execution.getCurrentActivityId();
        BpmnModel model = repositoryService.getBpmnModel(execution.getProcessDefinitionId());
        ApprovalNodeExtension ext = FlowableBpmnModelHelper.extractNodeExtension(model, activityId);

        long tenantId = toLong(execution.getVariable("tenantId"), 0L);
        String businessKey = String.valueOf(execution.getVariable("businessKey"));
        long operatorUserId = toLong(execution.getVariable("applicantUserIdLong"), 1L);
        String configJson = ext.ccConfigJson() != null ? ext.ccConfigJson() : ext.assigneeConfigJson();

        recordCc(tenantId, execution.getProcessInstanceId(), businessKey, activityId, ext.activityName(),
                operatorUserId, configJson);
    }

    public void recordCc(
            long tenantId,
            String processInstanceId,
            String businessKey,
            String activityId,
            String activityName,
            long operatorUserId,
            String ccConfigJson) {
        if (tenantId <= 0 || ccConfigJson == null || ccConfigJson.isBlank()) {
            return;
        }
        Set<Long> ccUsers = assigneeResolver.resolveUsersFromConfigJson(tenantId, ccConfigJson);
        Instant now = clock.instant();
        for (Long ccUserId : ccUsers) {
            ccRepository.save(new WorkflowCcRecord(
                    idGenerator.nextId(),
                    tenantId,
                    processInstanceId,
                    businessKey,
                    activityId,
                    activityName,
                    ccUserId,
                    "UNREAD",
                    null,
                    now));
            actionLogRepository.save(new WorkflowActionLog(
                    idGenerator.nextId(),
                    tenantId,
                    processInstanceId,
                    businessKey,
                    null,
                    activityId,
                    activityName,
                    "CC",
                    operatorUserId,
                    ccUserId,
                    "抄送知会",
                    null,
                    now));
        }
    }

    private static long toLong(Object val, long fallback) {
        if (val instanceof Number n) {
            return n.longValue();
        }
        if (val instanceof String s && !s.isBlank()) {
            try {
                return Long.parseUnsignedLong(s.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }
}
