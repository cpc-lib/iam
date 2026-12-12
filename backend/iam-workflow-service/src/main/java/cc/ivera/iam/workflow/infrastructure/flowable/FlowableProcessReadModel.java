package cc.ivera.iam.workflow.infrastructure.flowable;

import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort.ReturnableNode;
import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort.TaskContext;
import cc.ivera.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import cc.ivera.iam.workflow.domain.model.ApprovalNodeExtension;
import cc.ivera.iam.workflow.domain.model.WorkflowHighlightData;
import cc.ivera.iam.workflow.domain.model.WorkflowInstanceExt;
import cc.ivera.iam.workflow.domain.model.WorkflowTaskItem;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.engine.HistoryService;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.history.HistoricActivityInstance;
import org.flowable.engine.history.HistoricProcessInstance;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.task.api.Task;
import org.flowable.task.api.history.HistoricTaskInstance;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Read model of the Flowable engine: task inboxes, task context, returnable nodes, deployed BPMN source
 * and diagram highlight state. Never mutates process state.
 */
final class FlowableProcessReadModel {

    private final RepositoryService repositoryService;
    private final RuntimeService runtimeService;
    private final TaskService taskService;
    private final HistoryService historyService;
    private final WorkflowInstanceExtRepository instanceExtRepository;

    FlowableProcessReadModel(
            RepositoryService repositoryService,
            RuntimeService runtimeService,
            TaskService taskService,
            HistoryService historyService,
            WorkflowInstanceExtRepository instanceExtRepository) {
        this.repositoryService = Objects.requireNonNull(repositoryService);
        this.runtimeService = Objects.requireNonNull(runtimeService);
        this.taskService = Objects.requireNonNull(taskService);
        this.historyService = Objects.requireNonNull(historyService);
        this.instanceExtRepository = Objects.requireNonNull(instanceExtRepository);
    }

    List<WorkflowTaskItem> listPendingTasks(long tenantId, long assigneeUserId) {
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

    List<WorkflowTaskItem> listHandledTasks(long tenantId, long assigneeUserId) {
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

    TaskContext getActiveTask(long tenantId, String taskId) {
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

    List<ReturnableNode> listReturnableNodes(long tenantId, String taskId) {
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

    String getProcessBpmnXml(String processDefinitionId) {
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

    WorkflowHighlightData getHighlightData(long tenantId, String processInstanceId) {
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

    List<ApprovalNodeExtension> inspectProcessNodes(long tenantId, String processDefinitionKey) {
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

    Task requireTask(long tenantId, String taskId) {
        Task task = taskService.createTaskQuery()
                .taskId(taskId)
                .taskTenantId(Long.toUnsignedString(tenantId))
                .singleResult();
        if (task == null) {
            throw new IllegalArgumentException("Approval task not found or already completed: " + taskId);
        }
        return task;
    }
}
