package cc.ivera.iam.workflow.infrastructure.nativeengine;

import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.workflow.application.port.out.WorkflowActionLogRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowCcRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import cc.ivera.iam.workflow.domain.model.AddSignMode;
import cc.ivera.iam.workflow.domain.model.ApprovalNodeExtension;
import cc.ivera.iam.workflow.domain.model.ReturnTargetType;
import cc.ivera.iam.workflow.domain.model.WorkflowHighlightData;
import cc.ivera.iam.workflow.domain.model.WorkflowTaskItem;
import cc.ivera.iam.workflow.domain.service.CountersignDecisionEvaluator;
import cc.ivera.iam.workflow.domain.service.NativeBpmnGraphParser;
import cc.ivera.iam.workflow.domain.service.NativeConditionEvaluator;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeTaskRow;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Self-developed Native Multi-Stage Approval Engine implementing the same FlowableEnginePort contract.
 * Executes standard BPMN 2.0 XML directly without Flowable runtime tables (100% XML Mapper persistence).
 *
 * <p>The port surface stays here while the behaviour is delegated to dedicated collaborators:
 * {@link NativeApprovalLifecycleEngine} (forward flow), {@link NativeApprovalReturnFlow} (backward flow),
 * {@link NativeApprovalEngineQueries} (read model) and {@link NativeApprovalGraphNavigator} (graph traversal).
 */
public class NativeApprovalEngineAdapter implements FlowableEnginePort {

    private final NativeEnginePersistenceMapper mapper;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final NativeApprovalEngineQueries queries;
    private final NativeApprovalLifecycleEngine lifecycle;
    private final NativeApprovalReturnFlow returnFlow;

    public NativeApprovalEngineAdapter(
            NativeEnginePersistenceMapper mapper,
            NativeBpmnGraphParser graphParser,
            NativeConditionEvaluator conditionEvaluator,
            CountersignDecisionEvaluator countersignEvaluator,
            NativeAssigneeResolver assigneeResolver,
            WorkflowInstanceExtRepository instanceExtRepository,
            WorkflowCcRepository ccRepository,
            WorkflowActionLogRepository actionLogRepository,
            PositiveIdGenerator idGenerator,
            ObjectMapper objectMapper,
            Clock clock) {
        this.mapper = Objects.requireNonNull(mapper);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        NativeEngineJsonCodec codec = new NativeEngineJsonCodec(objectMapper);
        NativeApprovalGraphNavigator navigator = new NativeApprovalGraphNavigator(
                mapper, conditionEvaluator, assigneeResolver, ccRepository, actionLogRepository, idGenerator, codec);
        this.queries = new NativeApprovalEngineQueries(mapper, graphParser, codec, instanceExtRepository);
        this.lifecycle = new NativeApprovalLifecycleEngine(
                mapper, graphParser, countersignEvaluator, idGenerator, codec, queries, navigator, clock);
        this.returnFlow = new NativeApprovalReturnFlow(mapper, graphParser, codec, queries, navigator, clock);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DeploymentResult deployBpmn(long tenantId, String modelKey, String modelName, String bpmnXml) {
        return lifecycle.deployBpmn(tenantId, modelKey, modelName, bpmnXml);
    }

    @Override
    public StartedProcessResult startProcessByKey(
            long tenantId,
            String processDefinitionKey,
            String businessKey,
            Map<String, Object> variables) {
        return lifecycle.startProcessByKey(tenantId, processDefinitionKey, businessKey, variables);
    }

    @Override
    public List<WorkflowTaskItem> listPendingTasks(long tenantId, long assigneeUserId) {
        return queries.listPendingTasks(tenantId, assigneeUserId);
    }

    @Override
    public List<WorkflowTaskItem> listHandledTasks(long tenantId, long assigneeUserId) {
        return queries.listHandledTasks(tenantId, assigneeUserId);
    }

    @Override
    public TaskContext getActiveTask(long tenantId, String taskId) {
        return queries.getActiveTask(tenantId, taskId);
    }

    @Override
    public TaskOperationResult approveTask(long tenantId, String taskId, long operatorUserId, String comment) {
        return lifecycle.approveTask(tenantId, taskId, operatorUserId, comment);
    }

    @Override
    public TaskOperationResult rejectTask(long tenantId, String taskId, long operatorUserId, String comment) {
        return lifecycle.rejectTask(tenantId, taskId, operatorUserId, comment);
    }

    @Override
    public List<ReturnableNode> listReturnableNodes(long tenantId, String taskId) {
        return queries.listReturnableNodes(tenantId, taskId);
    }

    @Override
    public TaskOperationResult returnTask(
            long tenantId,
            String taskId,
            long operatorUserId,
            ReturnTargetType targetType,
            String targetActivityId,
            String comment) {
        return returnFlow.returnTask(tenantId, taskId, operatorUserId, targetType, targetActivityId, comment);
    }

    @Override
    public TaskOperationResult resubmitReturnedProcess(
            long tenantId,
            String processInstanceId,
            long applicantUserId,
            String justification,
            int durationHours) {
        return returnFlow.resubmitReturnedProcess(
                tenantId, processInstanceId, applicantUserId, justification, durationHours);
    }

    @Override
    public void transferTask(long tenantId, String taskId, long operatorUserId, long targetUserId, String comment) {
        NativeTaskRow task = queries.requirePendingTask(tenantId, taskId);
        String owner = (task.ownerUserId() == null || task.ownerUserId().isBlank())
                ? Long.toUnsignedString(operatorUserId)
                : task.ownerUserId();
        int updated = mapper.updateTaskAssigneeAndDelegation(
                tenantId, taskId, Long.toUnsignedString(targetUserId), owner, null, task.version());
        if (updated != 1) {
            throw new IllegalStateException("IAM_APPROVAL_CONCURRENT_MODIFICATION: failed to transfer task");
        }
    }

    @Override
    public void addSignTask(
            long tenantId,
            String taskId,
            long operatorUserId,
            AddSignMode mode,
            List<Long> additionalUserIds,
            String comment) {
        NativeTaskRow task = queries.requirePendingTask(tenantId, taskId);
        if (mode == AddSignMode.BEFORE) {
            if ("PENDING".equalsIgnoreCase(task.delegationState())) {
                throw new IllegalStateException(
                        "IAM_APPROVAL_ACTION_NOT_ALLOWED: task already has a pending before-add-sign");
            }
            String target = Long.toUnsignedString(additionalUserIds.get(0));
            int updated = mapper.updateTaskAssigneeAndDelegation(
                    tenantId, taskId, target, Long.toUnsignedString(operatorUserId), "PENDING", task.version());
            if (updated != 1) {
                throw new IllegalStateException("IAM_APPROVAL_CONCURRENT_MODIFICATION: failed to before-add-sign");
            }
        } else {
            Instant now = clock.instant();
            int seq = 1;
            for (Long uid : additionalUserIds) {
                long qid = idGenerator.nextId();
                mapper.insertAfterAddSign(
                        qid,
                        tenantId,
                        task.processInstanceId(),
                        task.nodeInstanceId(),
                        seq++,
                        "afterAddSign_" + qid,
                        task.activityName() + "（后加签）",
                        Long.toUnsignedString(uid),
                        now);
            }
        }
    }

    @Override
    public void cancelProcess(long tenantId, String processInstanceId, long operatorUserId, String reason) {
        lifecycle.cancelProcess(tenantId, processInstanceId, operatorUserId, reason);
    }

    @Override
    public String getProcessBpmnXml(String processDefinitionId) {
        return queries.getProcessBpmnXml(processDefinitionId);
    }

    @Override
    public WorkflowHighlightData getHighlightData(long tenantId, String processInstanceId) {
        return queries.getHighlightData(tenantId, processInstanceId);
    }

    @Override
    public List<ApprovalNodeExtension> inspectProcessNodes(long tenantId, String processDefinitionKey) {
        return queries.inspectProcessNodes(tenantId, processDefinitionKey);
    }
}
