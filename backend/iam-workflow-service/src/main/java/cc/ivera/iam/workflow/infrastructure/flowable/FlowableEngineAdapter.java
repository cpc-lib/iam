package cc.ivera.iam.workflow.infrastructure.flowable;

import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort;
import cc.ivera.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import cc.ivera.iam.workflow.domain.model.AddSignMode;
import cc.ivera.iam.workflow.domain.model.ApprovalNodeExtension;
import cc.ivera.iam.workflow.domain.model.ReturnTargetType;
import cc.ivera.iam.workflow.domain.model.WorkflowHighlightData;
import cc.ivera.iam.workflow.domain.model.WorkflowTaskItem;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.engine.HistoryService;
import org.flowable.engine.ManagementService;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.task.api.DelegationState;
import org.flowable.task.api.Task;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Hexagonal infrastructure adapter encapsulating all Flowable 7 engine interactions.
 *
 * <p>Read-only queries are delegated to {@link FlowableProcessReadModel} so this class only owns
 * process and task state transitions.
 */
public final class FlowableEngineAdapter implements FlowableEnginePort {

    private final RepositoryService repositoryService;
    private final RuntimeService runtimeService;
    private final TaskService taskService;
    private final HistoryService historyService;
    private final ManagementService managementService;
    private final FlowableCcDelegate ccDelegate;
    private final FlowableProcessReadModel readModel;

    public FlowableEngineAdapter(
            RepositoryService repositoryService,
            RuntimeService runtimeService,
            TaskService taskService,
            HistoryService historyService,
            ManagementService managementService,
            WorkflowInstanceExtRepository instanceExtRepository,
            FlowableCcDelegate ccDelegate) {
        this.repositoryService = Objects.requireNonNull(repositoryService);
        this.runtimeService = Objects.requireNonNull(runtimeService);
        this.taskService = Objects.requireNonNull(taskService);
        this.historyService = Objects.requireNonNull(historyService);
        this.managementService = Objects.requireNonNull(managementService);
        this.ccDelegate = ccDelegate;
        this.readModel = new FlowableProcessReadModel(
                repositoryService, runtimeService, taskService, historyService, instanceExtRepository);
    }

    @Override
    public DeploymentResult deployBpmn(long tenantId, String modelKey, String modelName, String bpmnXml) {
        String tenantStr = Long.toUnsignedString(tenantId);
        String resourceName = modelKey + ".bpmn20.xml";
        Deployment deployment = repositoryService.createDeployment()
                .tenantId(tenantStr)
                .key(modelKey)
                .name(modelName)
                .addString(resourceName, bpmnXml)
                .deploy();

        ProcessDefinition def = repositoryService.createProcessDefinitionQuery()
                .deploymentId(deployment.getId())
                .singleResult();
        if (def == null) {
            throw new IllegalStateException("Flowable deployment produced no process definition");
        }
        return new DeploymentResult(deployment.getId(), def.getId(), def.getKey(), def.getVersion());
    }

    @Override
    public StartedProcessResult startProcessByKey(
            long tenantId,
            String processDefinitionKey,
            String businessKey,
            Map<String, Object> variables) {
        String tenantStr = Long.toUnsignedString(tenantId);
        try {
            ProcessInstance instance = runtimeService.startProcessInstanceByKeyAndTenantId(
                    processDefinitionKey, businessKey, variables, tenantStr);
            return new StartedProcessResult(
                    instance.getId(),
                    instance.getProcessDefinitionId(),
                    instance.getProcessDefinitionKey(),
                    instance.getProcessDefinitionVersion());
        } catch (RuntimeException ex) {
            throw FlowableEngineSupport.unwrapBusinessException(ex);
        }
    }

    @Override
    public List<WorkflowTaskItem> listPendingTasks(long tenantId, long assigneeUserId) {
        return readModel.listPendingTasks(tenantId, assigneeUserId);
    }

    @Override
    public List<WorkflowTaskItem> listHandledTasks(long tenantId, long assigneeUserId) {
        return readModel.listHandledTasks(tenantId, assigneeUserId);
    }

    @Override
    public TaskContext getActiveTask(long tenantId, String taskId) {
        return readModel.getActiveTask(tenantId, taskId);
    }

    @Override
    public TaskOperationResult approveTask(long tenantId, String taskId, long operatorUserId, String comment) {
        Task task = readModel.requireTask(tenantId, taskId);
        String pid = task.getProcessInstanceId();
        String activityId = task.getTaskDefinitionKey();
        String activityName = task.getName();
        String businessKey = String.valueOf(runtimeService.getVariable(pid, "businessKey"));

        taskService.addComment(taskId, pid, comment);

        // Before-add-sign delegation resolution: return task back to original owner without advancing node
        if (task.getDelegationState() == DelegationState.PENDING) {
            taskService.resolveTask(taskId);
            return new TaskOperationResult(pid, businessKey, activityId, activityName, false, "IN_PROGRESS");
        }

        // Increment node approved counter
        String approvedKey = "approvedCount_" + activityId;
        int currentApproved = FlowableEngineSupport.toInt(runtimeService.getVariable(pid, approvedKey), 0);
        Map<String, Object> vars = new HashMap<>();
        vars.put(approvedKey, currentApproved + 1);
        vars.put("decision", "APPROVED");
        vars.put("approved", Boolean.TRUE);
        vars.put("rejected", Boolean.FALSE);
        vars.put("lastApproverUserId", operatorUserId);
        vars.put("lastComment", comment);

        BpmnModel model = repositoryService.getBpmnModel(task.getProcessDefinitionId());
        ApprovalNodeExtension nodeExt = FlowableBpmnModelHelper.extractNodeExtension(model, activityId);

        runtimeService.setVariables(pid, vars);
        taskService.complete(taskId);

        // Trigger node-level CC if node completed (no remaining active tasks for this activityId)
        long remainingSameActivity = taskService.createTaskQuery()
                .processInstanceId(pid)
                .taskDefinitionKey(activityId)
                .count();
        if (remainingSameActivity == 0 && ccDelegate != null && nodeExt.ccConfigJson() != null) {
            ccDelegate.recordCc(tenantId, pid, businessKey, activityId, activityName, operatorUserId, nodeExt.ccConfigJson());
        }

        boolean completed = runtimeService.createProcessInstanceQuery().processInstanceId(pid).count() == 0;
        String finalStatus = completed
                ? FlowableEngineSupport.resolveFinalStatus(historyService, pid, "APPROVED")
                : "IN_PROGRESS";
        return new TaskOperationResult(pid, businessKey, activityId, activityName, completed, finalStatus);
    }

    @Override
    public TaskOperationResult rejectTask(long tenantId, String taskId, long operatorUserId, String comment) {
        Task task = readModel.requireTask(tenantId, taskId);
        String pid = task.getProcessInstanceId();
        String activityId = task.getTaskDefinitionKey();
        String activityName = task.getName();
        String businessKey = String.valueOf(runtimeService.getVariable(pid, "businessKey"));

        taskService.addComment(taskId, pid, comment);

        // If delegated before-add-sign task is rejected, reject terminates or returns; here Fail-Closed rejects the instance
        String rejectedKey = "rejectedCount_" + activityId;
        int currentRejected = FlowableEngineSupport.toInt(runtimeService.getVariable(pid, rejectedKey), 0);
        Map<String, Object> vars = new HashMap<>();
        vars.put(rejectedKey, currentRejected + 1);
        vars.put("decision", "REJECTED");
        vars.put("approved", Boolean.FALSE);
        vars.put("rejected", Boolean.TRUE);
        vars.put("lastApproverUserId", operatorUserId);
        vars.put("lastComment", comment);

        boolean isMultiInstance = runtimeService.getVariable(task.getExecutionId(), "nrOfInstances") != null;
        if (isMultiInstance) {
            runtimeService.setVariables(pid, vars);
            taskService.complete(taskId);
            // If multi-instance node is still waiting for remaining quorum votes, do not force-kill yet
            long sameNodeRemaining = taskService.createTaskQuery()
                    .processInstanceId(pid)
                    .taskDefinitionKey(activityId)
                    .count();
            if (sameNodeRemaining > 0) {
                return new TaskOperationResult(pid, businessKey, activityId, activityName, false, "IN_PROGRESS");
            }
            // Node completed as REJECTED; if BPMN graph did not route to an EndEvent, terminate cleanly
            boolean stillRunning = runtimeService.createProcessInstanceQuery().processInstanceId(pid).count() > 0;
            if (stillRunning) {
                Object decisionVar = runtimeService.getVariable(pid, "decision");
                if ("REJECTED".equals(decisionVar)) {
                    runtimeService.deleteProcessInstance(pid, "REJECTED: " + comment);
                }
            }
        } else {
            runtimeService.setVariables(pid, vars);
            runtimeService.deleteProcessInstance(pid, "REJECTED: " + comment);
        }

        boolean completed = runtimeService.createProcessInstanceQuery().processInstanceId(pid).count() == 0;
        return new TaskOperationResult(
                pid, businessKey, activityId, activityName, completed, completed ? "REJECTED" : "IN_PROGRESS");
    }

    @Override
    public List<ReturnableNode> listReturnableNodes(long tenantId, String taskId) {
        return readModel.listReturnableNodes(tenantId, taskId);
    }

    @Override
    public TaskOperationResult returnTask(
            long tenantId,
            String taskId,
            long operatorUserId,
            ReturnTargetType targetType,
            String targetActivityId,
            String comment) {
        Task task = readModel.requireTask(tenantId, taskId);
        String pid = task.getProcessInstanceId();
        String currentActivityId = task.getTaskDefinitionKey();
        String currentActivityName = task.getName();
        String businessKey = String.valueOf(runtimeService.getVariable(pid, "businessKey"));

        taskService.addComment(taskId, pid, comment);

        BpmnModel model = repositoryService.getBpmnModel(task.getProcessDefinitionId());

        if (targetType == ReturnTargetType.APPLICANT) {
            String reviseNodeId = FlowableBpmnModelHelper.findApplicantReviseActivityId(model);
            String applicantUserIdStr = String.valueOf(runtimeService.getVariable(pid, "applicantUserId"));
            runtimeService.setVariable(pid, "returnedForRevision", Boolean.TRUE);
            runtimeService.setVariable(pid, "returnFromActivityId", currentActivityId);

            if (reviseNodeId != null) {
                runtimeService.createChangeActivityStateBuilder()
                        .processInstanceId(pid)
                        .moveActivityIdTo(currentActivityId, reviseNodeId)
                        .changeState();
            } else {
                // Reassign active task to applicant for revision when BPMN has no explicit revise node
                taskService.setOwner(taskId, task.getAssignee());
                taskService.setAssignee(taskId, applicantUserIdStr);
            }
            return new TaskOperationResult(pid, businessKey, currentActivityId, currentActivityName, false, "RETURNED_FOR_REVISION");
        }

        List<ReturnableNode> returnables = readModel.listReturnableNodes(tenantId, taskId);
        if (returnables.isEmpty()) {
            throw new IllegalStateException("IAM_APPROVAL_ACTION_NOT_ALLOWED: no previous completed approval node to return to");
        }

        String resolvedTarget;
        if (targetType == ReturnTargetType.PREVIOUS_NODE) {
            resolvedTarget = returnables.get(returnables.size() - 1).activityId();
        } else {
            boolean allowed = returnables.stream().anyMatch(n -> n.activityId().equals(targetActivityId));
            if (!allowed) {
                throw new IllegalStateException("IAM_APPROVAL_ACTION_NOT_ALLOWED: targetActivityId is not a completed prior node");
            }
            resolvedTarget = targetActivityId;
        }

        runtimeService.setVariable(pid, "approvedCount_" + resolvedTarget, 0);
        runtimeService.setVariable(pid, "rejectedCount_" + resolvedTarget, 0);
        runtimeService.setVariable(pid, "approvedCount_" + currentActivityId, 0);
        runtimeService.setVariable(pid, "rejectedCount_" + currentActivityId, 0);
        runtimeService.createChangeActivityStateBuilder()
                .processInstanceId(pid)
                .moveActivityIdTo(currentActivityId, resolvedTarget)
                .changeState();

        return new TaskOperationResult(pid, businessKey, currentActivityId, currentActivityName, false, "IN_PROGRESS");
    }

    @Override
    public TaskOperationResult resubmitReturnedProcess(
            long tenantId,
            String processInstanceId,
            long applicantUserId,
            String justification,
            int durationHours) {
        String tenantStr = Long.toUnsignedString(tenantId);
        String applicantStr = Long.toUnsignedString(applicantUserId);
        Task reviseTask = taskService.createTaskQuery()
                .processInstanceId(processInstanceId)
                .taskTenantId(tenantStr)
                .taskAssignee(applicantStr)
                .singleResult();
        if (reviseTask == null) {
            throw new IllegalStateException("IAM_APPROVAL_INVALID_STATUS: no active revision task for applicant");
        }
        String businessKey = String.valueOf(runtimeService.getVariable(processInstanceId, "businessKey"));
        Map<String, Object> vars = new HashMap<>();
        vars.put("justification", justification);
        vars.put("durationHours", durationHours);
        vars.put("riskLevel", durationHours > 168 ? "HIGH" : "NORMAL");
        vars.put("returnedForRevision", Boolean.FALSE);

        BpmnModel model = repositoryService.getBpmnModel(reviseTask.getProcessDefinitionId());
        String reviseNodeId = FlowableBpmnModelHelper.findApplicantReviseActivityId(model);
        if (reviseNodeId != null && reviseNodeId.equals(reviseTask.getTaskDefinitionKey())) {
            taskService.complete(reviseTask.getId(), vars);
        } else {
            runtimeService.setVariables(processInstanceId, vars);
            String originalOwner = reviseTask.getOwner();
            if (originalOwner != null && !originalOwner.isBlank()) {
                taskService.setAssignee(reviseTask.getId(), originalOwner);
            }
        }
        return new TaskOperationResult(
                processInstanceId, businessKey, reviseTask.getTaskDefinitionKey(), reviseTask.getName(), false, "IN_PROGRESS");
    }

    @Override
    public void transferTask(long tenantId, String taskId, long operatorUserId, long targetUserId, String comment) {
        Task task = readModel.requireTask(tenantId, taskId);
        taskService.addComment(taskId, task.getProcessInstanceId(), comment);
        if (task.getOwner() == null || task.getOwner().isBlank()) {
            taskService.setOwner(taskId, Long.toUnsignedString(operatorUserId));
        }
        taskService.setAssignee(taskId, Long.toUnsignedString(targetUserId));
    }

    @Override
    public void addSignTask(
            long tenantId,
            String taskId,
            long operatorUserId,
            AddSignMode mode,
            List<Long> additionalUserIds,
            String comment) {
        Task task = readModel.requireTask(tenantId, taskId);
        String pid = task.getProcessInstanceId();
        taskService.addComment(taskId, pid, comment);

        String targetAssignee = Long.toUnsignedString(additionalUserIds.get(0));
        if (mode == AddSignMode.BEFORE) {
            taskService.setOwner(taskId, Long.toUnsignedString(operatorUserId));
            taskService.delegateTask(taskId, targetAssignee);
        } else {
            // AFTER add-sign: dynamically inject serial UserTask(s) in reverse order so they execute in requested order
            for (int i = additionalUserIds.size() - 1; i >= 0; i--) {
                String uid = Long.toUnsignedString(additionalUserIds.get(i));
                managementService.executeCommand(new DynamicAfterAddSignCommand(
                        pid,
                        task.getTaskDefinitionKey(),
                        task.getName() + "（后加签）",
                        uid));
            }
        }
    }

    @Override
    public void cancelProcess(long tenantId, String processInstanceId, long operatorUserId, String reason) {
        if (runtimeService.createProcessInstanceQuery().processInstanceId(processInstanceId).count() > 0) {
            runtimeService.deleteProcessInstance(processInstanceId, "CANCELLED: " + reason);
        }
    }

    @Override
    public String getProcessBpmnXml(String processDefinitionId) {
        return readModel.getProcessBpmnXml(processDefinitionId);
    }

    @Override
    public WorkflowHighlightData getHighlightData(long tenantId, String processInstanceId) {
        return readModel.getHighlightData(tenantId, processInstanceId);
    }

    @Override
    public List<ApprovalNodeExtension> inspectProcessNodes(long tenantId, String processDefinitionKey) {
        return readModel.inspectProcessNodes(tenantId, processDefinitionKey);
    }
}
