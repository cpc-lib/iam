package cc.ivera.iam.workflow.infrastructure.nativeengine;

import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort.ReturnableNode;
import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort.TaskContext;
import cc.ivera.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import cc.ivera.iam.workflow.domain.model.ApprovalNodeExtension;
import cc.ivera.iam.workflow.domain.model.NativeBpmnGraph;
import cc.ivera.iam.workflow.domain.model.WorkflowHighlightData;
import cc.ivera.iam.workflow.domain.model.WorkflowInstanceExt;
import cc.ivera.iam.workflow.domain.model.WorkflowTaskItem;
import cc.ivera.iam.workflow.domain.service.NativeBpmnGraphParser;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeDefinitionRow;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeInstanceRow;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeNodeInstanceRow;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeTaskRow;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Read model of the native approval engine: task inboxes, task context, returnable nodes, BPMN source
 * and diagram highlight state. Holds no transaction boundaries and never mutates the instance.
 */
final class NativeApprovalEngineQueries {

    private final NativeEnginePersistenceMapper mapper;
    private final NativeBpmnGraphParser graphParser;
    private final NativeEngineJsonCodec codec;
    private final WorkflowInstanceExtRepository instanceExtRepository;

    NativeApprovalEngineQueries(
            NativeEnginePersistenceMapper mapper,
            NativeBpmnGraphParser graphParser,
            NativeEngineJsonCodec codec,
            WorkflowInstanceExtRepository instanceExtRepository) {
        this.mapper = Objects.requireNonNull(mapper);
        this.graphParser = Objects.requireNonNull(graphParser);
        this.codec = Objects.requireNonNull(codec);
        this.instanceExtRepository = Objects.requireNonNull(instanceExtRepository);
    }

    List<WorkflowTaskItem> listPendingTasks(long tenantId, long assigneeUserId) {
        List<NativeTaskRow> rows = mapper.selectPendingTasksByAssignee(tenantId, Long.toUnsignedString(assigneeUserId));
        return rows.stream().map(r -> toTaskItem(tenantId, r, true)).toList();
    }

    List<WorkflowTaskItem> listHandledTasks(long tenantId, long assigneeUserId) {
        List<NativeTaskRow> rows = mapper.selectHandledTasksByAssignee(tenantId, Long.toUnsignedString(assigneeUserId));
        return rows.stream().map(r -> toTaskItem(tenantId, r, false)).toList();
    }

    TaskContext getActiveTask(long tenantId, String taskId) {
        NativeTaskRow task = mapper.selectTaskByTaskId(tenantId, taskId);
        if (task == null || !"PENDING".equals(task.status())) {
            return null;
        }
        NativeInstanceRow inst = mapper.selectInstanceByPid(tenantId, task.processInstanceId());
        if (inst == null) {
            return null;
        }
        NativeDefinitionRow def = mapper.selectDefinitionById(inst.processDefId());
        NativeBpmnGraph graph = def == null ? null : graphParser.parse(def.bpmnXml());
        NativeBpmnGraph.GraphNode graphNode = graph == null ? null : graph.node(task.activityId());
        ApprovalNodeExtension ext = graphNode != null && graphNode.extension() != null
                ? graphNode.extension()
                : ApprovalNodeExtension.defaultFor(task.activityId(), task.activityName());

        return new TaskContext(
                task.taskId(),
                task.processInstanceId(),
                inst.processDefId(),
                inst.businessKey(),
                task.activityId(),
                task.activityName(),
                task.assigneeUserId(),
                task.ownerUserId(),
                task.delegationState(),
                inst.applicantUserId(),
                ext);
    }

    List<ReturnableNode> listReturnableNodes(long tenantId, String taskId) {
        NativeTaskRow task = requirePendingTask(tenantId, taskId);
        List<NativeNodeInstanceRow> nodes = mapper.selectNodeInstancesByPid(tenantId, task.processInstanceId());
        Map<String, ReturnableNode> unique = new LinkedHashMap<>();
        for (NativeNodeInstanceRow n : nodes) {
            if ("APPROVED".equals(n.status())
                    && "APPROVAL".equals(n.nodeType())
                    && n.nextActivityOverride() == null
                    && !n.activityId().equals(task.activityId())) {
                unique.put(n.activityId(), new ReturnableNode(n.activityId(), n.activityName(), n.nodeType()));
            }
        }
        return List.copyOf(unique.values());
    }

    String getProcessBpmnXml(String processDefinitionId) {
        NativeDefinitionRow def = mapper.selectDefinitionById(processDefinitionId);
        return def == null ? "" : def.bpmnXml();
    }

    WorkflowHighlightData getHighlightData(long tenantId, String processInstanceId) {
        NativeInstanceRow inst = mapper.selectInstanceByPid(tenantId, processInstanceId);
        List<NativeNodeInstanceRow> nodes = mapper.selectNodeInstancesByPid(tenantId, processInstanceId);

        Set<String> completed = new LinkedHashSet<>();
        Set<String> active = new LinkedHashSet<>();
        Set<String> rejected = new LinkedHashSet<>();

        for (NativeNodeInstanceRow n : nodes) {
            switch (n.status()) {
                case "ACTIVE" -> active.add(n.activityId());
                case "REJECTED" -> rejected.add(n.activityId());
                case "APPROVED" -> completed.add(n.activityId());
                default -> {
                    // RETURNED / CANCELLED
                }
            }
        }
        completed.removeAll(active);
        completed.removeAll(rejected);

        Set<String> flows = inst == null ? Set.of() : codec.parseFlowSet(inst.completedFlowsJson());
        return new WorkflowHighlightData(
                List.copyOf(completed), List.copyOf(active), List.copyOf(rejected), List.copyOf(flows));
    }

    List<ApprovalNodeExtension> inspectProcessNodes(long tenantId, String processDefinitionKey) {
        NativeDefinitionRow def = mapper.selectLatestDefinitionByKey(tenantId, processDefinitionKey);
        if (def == null) {
            return List.of();
        }
        return graphParser.parse(def.bpmnXml()).approvalAndCcNodes();
    }

    NativeTaskRow requirePendingTask(long tenantId, String taskId) {
        NativeTaskRow task = mapper.selectTaskByTaskId(tenantId, taskId);
        if (task == null || !"PENDING".equals(task.status())) {
            throw new IllegalArgumentException("Approval task not found or already completed: " + taskId);
        }
        return task;
    }

    NativeInstanceRow requireInstance(long tenantId, String processInstanceId) {
        NativeInstanceRow inst = mapper.selectInstanceByPid(tenantId, processInstanceId);
        if (inst == null) {
            throw new IllegalArgumentException("Workflow instance not found: " + processInstanceId);
        }
        return inst;
    }

    private WorkflowTaskItem toTaskItem(long tenantId, NativeTaskRow t, boolean isActive) {
        WorkflowInstanceExt ext = instanceExtRepository
                .findByProcessInstanceId(tenantId, t.processInstanceId()).orElse(null);
        NativeInstanceRow inst = mapper.selectInstanceByPid(tenantId, t.processInstanceId());
        ApprovalNodeExtension nodeExt = ApprovalNodeExtension.defaultFor(t.activityId(), t.activityName());
        if (inst != null) {
            NativeDefinitionRow def = mapper.selectDefinitionById(inst.processDefId());
            if (def != null) {
                NativeBpmnGraph.GraphNode gn = graphParser.parse(def.bpmnXml()).node(t.activityId());
                if (gn != null && gn.extension() != null) {
                    nodeExt = gn.extension();
                }
            }
        }
        return new WorkflowTaskItem(
                t.taskId(),
                t.processInstanceId(),
                ext != null ? ext.businessKey() : (inst != null ? inst.businessKey() : null),
                t.activityId(),
                t.activityName(),
                t.assigneeUserId(),
                t.ownerUserId(),
                t.delegationState(),
                nodeExt.nodeType(),
                nodeExt.approvalMode().name(),
                isActive && nodeExt.allowReturn(),
                isActive && nodeExt.allowTransfer(),
                isActive && nodeExt.allowAddSign(),
                ext == null ? null : ext.requestType(),
                ext != null ? Long.toUnsignedString(ext.applicantUserId())
                        : (inst != null ? Long.toUnsignedString(inst.applicantUserId()) : null),
                ext == null ? null : Long.toUnsignedString(ext.targetId()),
                ext == null ? null : ext.targetName(),
                ext == null ? null : ext.justification(),
                ext == null ? 0 : ext.durationHours(),
                t.createdAt(),
                t.completedAt());
    }
}
