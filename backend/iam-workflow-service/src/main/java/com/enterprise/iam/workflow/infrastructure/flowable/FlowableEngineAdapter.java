package com.enterprise.iam.workflow.infrastructure.flowable;

import com.enterprise.iam.workflow.application.port.out.FlowableEnginePort;
import com.enterprise.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import com.enterprise.iam.workflow.domain.model.AddSignMode;
import com.enterprise.iam.workflow.domain.model.ApprovalNodeExtension;
import com.enterprise.iam.workflow.domain.model.ReturnTargetType;
import com.enterprise.iam.workflow.domain.model.WorkflowHighlightData;
import com.enterprise.iam.workflow.domain.model.WorkflowInstanceExt;
import com.enterprise.iam.workflow.domain.model.WorkflowTaskItem;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.engine.HistoryService;
import org.flowable.engine.ManagementService;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.history.HistoricActivityInstance;
import org.flowable.engine.history.HistoricProcessInstance;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.task.api.DelegationState;
import org.flowable.task.api.Task;
import org.flowable.task.api.history.HistoricTaskInstance;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Hexagonal infrastructure adapter encapsulating all Flowable 7 engine interactions.
 */
public final class FlowableEngineAdapter implements FlowableEnginePort {

    private final RepositoryService repositoryService;
    private final RuntimeService runtimeService;
    private final TaskService taskService;
    private final HistoryService historyService;
    private final ManagementService managementService;
    private final WorkflowInstanceExtRepository instanceExtRepository;
    private final FlowableCcDelegate ccDelegate;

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
        this.instanceExtRepository = Objects.requireNonNull(instanceExtRepository);
        this.ccDelegate = ccDelegate;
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
            throw unwrapBusinessException(ex);
        }
    }

    @Override
    public List<WorkflowTaskItem> listPendingTasks(long tenantId, long assigneeUserId) {
        String tenantStr = Long.toUnsignedString(tenantId);
        String userStr = Long.toUnsignedString(assigneeUserId);
        List<Task> tasks = taskService.createTaskQuery()
                .taskTenantId(tenantStr)
                .taskAssignee(userStr)
                .orderByTaskCreateTime().desc()
                .list();
        List<WorkflowTaskItem> items = new ArrayList<>(tasks.size());
        for (Task t : tasks) {
            WorkflowInstanceExt ext = instanceExtRepository
                    .findByProcessInstanceId(tenantId, t.getProcessInstanceId()).orElse(null);
            BpmnModel model = repositoryService.getBpmnModel(t.getProcessDefinitionId());
            ApprovalNodeExtension nodeExt = FlowableBpmnModelHelper.extractNodeExtension(model, t.getTaskDefinitionKey());
            items.add(new WorkflowTaskItem(
                    t.getId(),
                    t.getProcessInstanceId(),
                    ext == null ? null : ext.businessKey(),
                    t.getTaskDefinitionKey(),
                    t.getName(),
                    t.getAssignee(),
                    t.getOwner(),
                    t.getDelegationState() == null ? null : t.getDelegationState().name(),
                    nodeExt.nodeType(),
                    nodeExt.approvalMode().name(),
                    nodeExt.allowReturn(),
                    nodeExt.allowTransfer(),
                    nodeExt.allowAddSign(),
                    ext == null ? null : ext.requestType(),
                    ext == null ? null : Long.toUnsignedString(ext.applicantUserId()),
                    ext == null ? null : Long.toUnsignedString(ext.targetId()),
                    ext == null ? null : ext.targetName(),
                    ext == null ? null : ext.justification(),
                    ext == null ? 0 : ext.durationHours(),
                    t.getCreateTime() == null ? null : t.getCreateTime().toInstant(),
                    null));
        }
        return items;
    }

    @Override
    public List<WorkflowTaskItem> listHandledTasks(long tenantId, long assigneeUserId) {
        String tenantStr = Long.toUnsignedString(tenantId);
        String userStr = Long.toUnsignedString(assigneeUserId);
        List<HistoricTaskInstance> tasks = historyService.createHistoricTaskInstanceQuery()
                .taskTenantId(tenantStr)
                .taskAssignee(userStr)
                .finished()
                .orderByHistoricTaskInstanceEndTime().desc()
                .listPage(0, 100);
        List<WorkflowTaskItem> items = new ArrayList<>(tasks.size());
        for (HistoricTaskInstance t : tasks) {
            WorkflowInstanceExt ext = instanceExtRepository
                    .findByProcessInstanceId(tenantId, t.getProcessInstanceId()).orElse(null);
            items.add(new WorkflowTaskItem(
                    t.getId(),
                    t.getProcessInstanceId(),
                    ext == null ? null : ext.businessKey(),
                    t.getTaskDefinitionKey(),
                    t.getName(),
                    t.getAssignee(),
                    t.getOwner(),
                    null,
                    "APPROVAL",
                    "OR_SIGN",
                    false,
                    false,
                    false,
                    ext == null ? null : ext.requestType(),
                    ext == null ? null : Long.toUnsignedString(ext.applicantUserId()),
                    ext == null ? null : Long.toUnsignedString(ext.targetId()),
                    ext == null ? null : ext.targetName(),
                    ext == null ? null : ext.justification(),
                    ext == null ? 0 : ext.durationHours(),
                    t.getCreateTime() == null ? null : t.getCreateTime().toInstant(),
                    t.getEndTime() == null ? null : t.getEndTime().toInstant()));
        }
        return items;
    }

    @Override
    public TaskContext getActiveTask(long tenantId, String taskId) {
        String tenantStr = Long.toUnsignedString(tenantId);
        Task task = taskService.createTaskQuery()
                .taskId(taskId)
                .taskTenantId(tenantStr)
                .singleResult();
        if (task == null) {
            return null;
        }
        WorkflowInstanceExt ext = instanceExtRepository
                .findByProcessInstanceId(tenantId, task.getProcessInstanceId()).orElse(null);
        BpmnModel model = repositoryService.getBpmnModel(task.getProcessDefinitionId());
        ApprovalNodeExtension nodeExt = FlowableBpmnModelHelper.extractNodeExtension(model, task.getTaskDefinitionKey());
        Object appVar = runtimeService.getVariable(task.getProcessInstanceId(), "applicantUserIdLong");
        long applicantId = ext != null ? ext.applicantUserId()
                : (appVar instanceof Number n ? n.longValue() : 0L);
        String businessKey = ext != null ? ext.businessKey()
                : String.valueOf(runtimeService.getVariable(task.getProcessInstanceId(), "businessKey"));

        return new TaskContext(
                task.getId(),
                task.getProcessInstanceId(),
                task.getProcessDefinitionId(),
                businessKey,
                task.getTaskDefinitionKey(),
                task.getName(),
                task.getAssignee(),
                task.getOwner(),
                task.getDelegationState() == null ? null : task.getDelegationState().name(),
                applicantId,
                nodeExt);
    }

    @Override
    public TaskOperationResult approveTask(long tenantId, String taskId, long operatorUserId, String comment) {
        Task task = requireTask(tenantId, taskId);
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
        int currentApproved = toInt(runtimeService.getVariable(pid, approvedKey), 0);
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
        String finalStatus = completed ? resolveFinalStatus(pid, "APPROVED") : "IN_PROGRESS";
        return new TaskOperationResult(pid, businessKey, activityId, activityName, completed, finalStatus);
    }

    @Override
    public TaskOperationResult rejectTask(long tenantId, String taskId, long operatorUserId, String comment) {
        Task task = requireTask(tenantId, taskId);
        String pid = task.getProcessInstanceId();
        String activityId = task.getTaskDefinitionKey();
        String activityName = task.getName();
        String businessKey = String.valueOf(runtimeService.getVariable(pid, "businessKey"));

        taskService.addComment(taskId, pid, comment);

        // If delegated before-add-sign task is rejected, reject terminates or returns; here Fail-Closed rejects the instance
        String rejectedKey = "rejectedCount_" + activityId;
        int currentRejected = toInt(runtimeService.getVariable(pid, rejectedKey), 0);
        Map<String, Object> vars = new HashMap<>();
        vars.put(rejectedKey, currentRejected + 1);
        vars.put("decision", "REJECTED");
        vars.put("approved", Boolean.FALSE);
        vars.put("rejected", Boolean.TRUE);
        vars.put("lastApproverUserId", operatorUserId);
        vars.put("lastComment", comment);

        BpmnModel model = repositoryService.getBpmnModel(task.getProcessDefinitionId());
        ApprovalNodeExtension nodeExt = FlowableBpmnModelHelper.extractNodeExtension(model, activityId);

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
        Task task = requireTask(tenantId, taskId);
        String pid = task.getProcessInstanceId();
        List<HistoricActivityInstance> finishedTasks = historyService.createHistoricActivityInstanceQuery()
                .processInstanceId(pid)
                .activityType("userTask")
                .finished()
                .orderByHistoricActivityInstanceEndTime().asc()
                .list();

        Map<String, ReturnableNode> unique = new LinkedHashMap<>();
        for (HistoricActivityInstance h : finishedTasks) {
            if (!h.getActivityId().equals(task.getTaskDefinitionKey())) {
                unique.put(h.getActivityId(), new ReturnableNode(
                        h.getActivityId(),
                        h.getActivityName() == null ? h.getActivityId() : h.getActivityName(),
                        "APPROVAL"));
            }
        }
        return List.copyOf(unique.values());
    }

    @Override
    public TaskOperationResult returnTask(
            long tenantId,
            String taskId,
            long operatorUserId,
            ReturnTargetType targetType,
            String targetActivityId,
            String comment) {
        Task task = requireTask(tenantId, taskId);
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

        List<ReturnableNode> returnables = listReturnableNodes(tenantId, taskId);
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
        Task task = requireTask(tenantId, taskId);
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
        Task task = requireTask(tenantId, taskId);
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
        ProcessDefinition def = repositoryService.createProcessDefinitionQuery()
                .processDefinitionId(processDefinitionId)
                .singleResult();
        if (def == null) {
            return "";
        }
        try (InputStream in = repositoryService.getResourceAsStream(def.getDeploymentId(), def.getResourceName())) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            return "";
        }
    }

    @Override
    public WorkflowHighlightData getHighlightData(long tenantId, String processInstanceId) {
        List<HistoricActivityInstance> activities = historyService.createHistoricActivityInstanceQuery()
                .processInstanceId(processInstanceId)
                .orderByHistoricActivityInstanceStartTime().asc()
                .list();

        Set<String> completedActivities = new LinkedHashSet<>();
        Set<String> activeActivities = new LinkedHashSet<>();
        Set<String> rejectedActivities = new LinkedHashSet<>();
        Set<String> completedFlows = new LinkedHashSet<>();

        HistoricProcessInstance hpi = historyService.createHistoricProcessInstanceQuery()
                .processInstanceId(processInstanceId)
                .singleResult();
        boolean wasRejected = hpi != null && hpi.getDeleteReason() != null
                && hpi.getDeleteReason().startsWith("REJECTED");

        for (HistoricActivityInstance act : activities) {
            if ("sequenceFlow".equals(act.getActivityType())) {
                completedFlows.add(act.getActivityId());
            } else if (act.getEndTime() == null) {
                activeActivities.add(act.getActivityId());
            } else if (wasRejected && act.getDeleteReason() != null && act.getDeleteReason().startsWith("REJECTED")) {
                rejectedActivities.add(act.getActivityId());
            } else {
                completedActivities.add(act.getActivityId());
            }
        }
        completedActivities.removeAll(activeActivities);
        completedActivities.removeAll(rejectedActivities);

        return new WorkflowHighlightData(
                List.copyOf(completedActivities),
                List.copyOf(activeActivities),
                List.copyOf(rejectedActivities),
                List.copyOf(completedFlows));
    }

    @Override
    public List<ApprovalNodeExtension> inspectProcessNodes(long tenantId, String processDefinitionKey) {
        String tenantStr = Long.toUnsignedString(tenantId);
        ProcessDefinition def = repositoryService.createProcessDefinitionQuery()
                .processDefinitionKey(processDefinitionKey)
                .processDefinitionTenantId(tenantStr)
                .latestVersion()
                .singleResult();
        if (def == null) {
            return List.of();
        }
        BpmnModel model = repositoryService.getBpmnModel(def.getId());
        return FlowableBpmnModelHelper.extractAllApprovalNodes(model);
    }

    private Task requireTask(long tenantId, String taskId) {
        Task task = taskService.createTaskQuery()
                .taskId(taskId)
                .taskTenantId(Long.toUnsignedString(tenantId))
                .singleResult();
        if (task == null) {
            throw new IllegalArgumentException("Approval task not found or already completed: " + taskId);
        }
        return task;
    }

    private String resolveFinalStatus(String processInstanceId, String defaultStatus) {
        HistoricProcessInstance hpi = historyService.createHistoricProcessInstanceQuery()
                .processInstanceId(processInstanceId)
                .singleResult();
        if (hpi != null && hpi.getDeleteReason() != null) {
            if (hpi.getDeleteReason().startsWith("REJECTED")) {
                return "REJECTED";
            }
            if (hpi.getDeleteReason().startsWith("CANCELLED")) {
                return "CANCELLED";
            }
        }
        var decisionVar = historyService.createHistoricVariableInstanceQuery()
                .processInstanceId(processInstanceId)
                .variableName("decision")
                .singleResult();
        if (decisionVar != null && "REJECTED".equals(String.valueOf(decisionVar.getValue()))) {
            return "REJECTED";
        }
        return defaultStatus;
    }

    private static RuntimeException unwrapBusinessException(RuntimeException ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            if (cursor instanceof IllegalStateException ise) {
                return ise;
            }
            cursor = cursor.getCause();
        }
        return ex;
    }

    private static int toInt(Object val, int fallback) {
        if (val instanceof Number n) {
            return n.intValue();
        }
        return fallback;
    }
}
