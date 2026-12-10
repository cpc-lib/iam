package com.enterprise.iam.workflow.infrastructure.nativeengine;

import com.enterprise.iam.workflow.application.port.out.FlowableEnginePort;
import com.enterprise.iam.workflow.application.port.out.PositiveIdGenerator;
import com.enterprise.iam.workflow.application.port.out.WorkflowActionLogRepository;
import com.enterprise.iam.workflow.application.port.out.WorkflowCcRepository;
import com.enterprise.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import com.enterprise.iam.workflow.domain.model.AddSignMode;
import com.enterprise.iam.workflow.domain.model.ApprovalMode;
import com.enterprise.iam.workflow.domain.model.ApprovalNodeExtension;
import com.enterprise.iam.workflow.domain.model.NativeBpmnGraph;
import com.enterprise.iam.workflow.domain.model.ReturnTargetType;
import com.enterprise.iam.workflow.domain.model.WorkflowActionLog;
import com.enterprise.iam.workflow.domain.model.WorkflowCcRecord;
import com.enterprise.iam.workflow.domain.model.WorkflowHighlightData;
import com.enterprise.iam.workflow.domain.model.WorkflowInstanceExt;
import com.enterprise.iam.workflow.domain.model.WorkflowTaskItem;
import com.enterprise.iam.workflow.domain.service.CountersignDecisionEvaluator;
import com.enterprise.iam.workflow.domain.service.NativeBpmnGraphParser;
import com.enterprise.iam.workflow.domain.service.NativeConditionEvaluator;
import com.enterprise.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper;
import com.enterprise.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeAfterAddSignRow;
import com.enterprise.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeDefinitionRow;
import com.enterprise.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeInstanceRow;
import com.enterprise.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeNodeInstanceRow;
import com.enterprise.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeTaskRow;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Self-developed Native Multi-Stage Approval Engine implementing the same FlowableEnginePort contract.
 * Executes standard BPMN 2.0 XML directly without Flowable runtime tables (100% XML Mapper persistence).
 */
public class NativeApprovalEngineAdapter implements FlowableEnginePort {

    private static final int MAX_GRAPH_HOPS = 64;

    private final NativeEnginePersistenceMapper mapper;
    private final NativeBpmnGraphParser graphParser;
    private final NativeConditionEvaluator conditionEvaluator;
    private final CountersignDecisionEvaluator countersignEvaluator;
    private final NativeAssigneeResolver assigneeResolver;
    private final WorkflowInstanceExtRepository instanceExtRepository;
    private final WorkflowCcRepository ccRepository;
    private final WorkflowActionLogRepository actionLogRepository;
    private final PositiveIdGenerator idGenerator;
    private final ObjectMapper objectMapper;
    private final Clock clock;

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
        this.graphParser = Objects.requireNonNull(graphParser);
        this.conditionEvaluator = Objects.requireNonNull(conditionEvaluator);
        this.countersignEvaluator = Objects.requireNonNull(countersignEvaluator);
        this.assigneeResolver = Objects.requireNonNull(assigneeResolver);
        this.instanceExtRepository = Objects.requireNonNull(instanceExtRepository);
        this.ccRepository = Objects.requireNonNull(ccRepository);
        this.actionLogRepository = Objects.requireNonNull(actionLogRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.clock = Objects.requireNonNull(clock);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public DeploymentResult deployBpmn(long tenantId, String modelKey, String modelName, String bpmnXml) {
        NativeBpmnGraph graph = graphParser.parse(bpmnXml);
        String defKey = graph.processId();
        Integer maxVer = mapper.selectMaxDefinitionVersion(tenantId, defKey);
        int nextVer = (maxVer == null ? 0 : maxVer) + 1;

        long id = idGenerator.nextId();
        String deploymentId = "native-dep-" + id;
        String processDefId = defKey + ":" + nextVer + ":" + id;
        mapper.insertDefinition(id, tenantId, processDefId, defKey, modelName, nextVer, deploymentId, bpmnXml, clock.instant());
        return new DeploymentResult(deploymentId, processDefId, defKey, nextVer);
    }

    @Override
    public StartedProcessResult startProcessByKey(
            long tenantId,
            String processDefinitionKey,
            String businessKey,
            Map<String, Object> variables) {
        NativeDefinitionRow def = mapper.selectLatestDefinitionByKey(tenantId, processDefinitionKey);
        if (def == null) {
            throw new IllegalStateException("IAM_APPROVAL_WORKFLOW_NOT_CONFIGURED: no native definition deployed for " + processDefinitionKey);
        }
        NativeBpmnGraph graph = graphParser.parse(def.bpmnXml());
        Instant now = clock.instant();
        long instRowId = idGenerator.nextId();
        String pid = "native-pi-" + instRowId;

        Map<String, Object> vars = new LinkedHashMap<>(variables);
        long applicantUserId = toLong(vars.get("applicantUserIdLong"), toLong(vars.get("applicantUserId"), 0L));
        Set<String> completedFlows = new LinkedHashSet<>();

        mapper.insertInstance(
                instRowId, tenantId, pid, def.processDefId(), def.processDefKey(), def.defVersion(),
                businessKey, applicantUserId, "IN_PROGRESS",
                toJson(vars), toJson(completedFlows), now);

        // Advance from startEvent to first interactive userTask (or endEvent)
        advanceFromActivity(tenantId, pid, businessKey, graph, graph.startActivityId(), vars, completedFlows, applicantUserId, now);

        return new StartedProcessResult(pid, def.processDefId(), def.processDefKey(), def.defVersion());
    }

    @Override
    public List<WorkflowTaskItem> listPendingTasks(long tenantId, long assigneeUserId) {
        List<NativeTaskRow> rows = mapper.selectPendingTasksByAssignee(tenantId, Long.toUnsignedString(assigneeUserId));
        return rows.stream().map(r -> toTaskItem(tenantId, r, true)).toList();
    }

    @Override
    public List<WorkflowTaskItem> listHandledTasks(long tenantId, long assigneeUserId) {
        List<NativeTaskRow> rows = mapper.selectHandledTasksByAssignee(tenantId, Long.toUnsignedString(assigneeUserId));
        return rows.stream().map(r -> toTaskItem(tenantId, r, false)).toList();
    }

    @Override
    public TaskContext getActiveTask(long tenantId, String taskId) {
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

    @Override
    public TaskOperationResult approveTask(long tenantId, String taskId, long operatorUserId, String comment) {
        NativeTaskRow task = requirePendingTask(tenantId, taskId);
        NativeInstanceRow inst = requireInstance(tenantId, task.processInstanceId());
        Instant now = clock.instant();

        // Before-add-sign resolution: return task to original owner without advancing node
        if ("PENDING".equalsIgnoreCase(task.delegationState()) && task.ownerUserId() != null) {
            int updated = mapper.updateTaskAssigneeAndDelegation(
                    tenantId, taskId, task.ownerUserId(), task.ownerUserId(), "RESOLVED", task.version());
            if (updated != 1) {
                throw new IllegalStateException("IAM_APPROVAL_CONCURRENT_MODIFICATION: task version conflict");
            }
            return new TaskOperationResult(
                    inst.processInstanceId(), inst.businessKey(), task.activityId(), task.activityName(), false, "IN_PROGRESS");
        }

        if (mapper.completeTask(tenantId, taskId, "APPROVED", comment, now, task.version()) != 1) {
            throw new IllegalStateException("IAM_APPROVAL_CONCURRENT_MODIFICATION: task already processed");
        }

        NativeNodeInstanceRow node = mapper.selectNodeInstanceById(tenantId, task.nodeInstanceId());
        int newApproved = node.approvedCount() + 1;
        CountersignDecisionEvaluator.Outcome outcome = countersignEvaluator.evaluate(
                ApprovalMode.valueOf(node.approvalMode()),
                node.quorumThreshold(),
                node.totalTasks(),
                newApproved,
                node.rejectedCount());

        if (outcome == CountersignDecisionEvaluator.Outcome.PENDING) {
            mapper.updateNodeInstanceCountsAndStatus(tenantId, node.id(), newApproved, node.rejectedCount(), "ACTIVE", null);
            return new TaskOperationResult(
                    inst.processInstanceId(), inst.businessKey(), task.activityId(), task.activityName(), false, "IN_PROGRESS");
        }

        // Node completed (APPROVED)
        mapper.updateNodeInstanceCountsAndStatus(tenantId, node.id(), newApproved, node.rejectedCount(), "APPROVED", now);
        mapper.cancelPendingTasksByNode(tenantId, node.id(), "AUTO_CANCELLED", now);

        NativeDefinitionRow def = mapper.selectDefinitionById(inst.processDefId());
        NativeBpmnGraph graph = graphParser.parse(def.bpmnXml());
        Map<String, Object> vars = parseVariables(inst.variablesJson());
        Set<String> completedFlows = parseFlowSet(inst.completedFlowsJson());

        vars.put("decision", "APPROVED");
        vars.put("approved", Boolean.TRUE);
        vars.put("rejected", Boolean.FALSE);
        vars.put("lastApproverUserId", operatorUserId);
        vars.put("lastComment", comment);

        // Node-level CC
        NativeBpmnGraph.GraphNode graphNode = graph.node(node.activityId());
        if (graphNode != null && graphNode.extension() != null && graphNode.extension().ccConfigJson() != null) {
            recordCc(tenantId, inst.processInstanceId(), inst.businessKey(), node.activityId(), node.activityName(),
                    operatorUserId, graphNode.extension().ccConfigJson(), now);
        }

        // Check queued after-add-sign nodes first (supports chaining multiple after-add-sign approvers)
        long queueOwnerNodeId = node.id();
        String resumeFrom = node.activityId();
        if (node.nextActivityOverride() != null && node.nextActivityOverride().contains("::")) {
            String[] parts = node.nextActivityOverride().split("::", 2);
            queueOwnerNodeId = Long.parseUnsignedLong(parts[0]);
            resumeFrom = parts[1];
        } else if (node.nextActivityOverride() != null) {
            resumeFrom = node.nextActivityOverride();
        }

        List<NativeAfterAddSignRow> afterQueue = mapper.selectUnconsumedAfterAddSigns(
                tenantId, inst.processInstanceId(), queueOwnerNodeId);
        if (!afterQueue.isEmpty()) {
            NativeAfterAddSignRow nextAfter = afterQueue.get(0);
            mapper.markAfterAddSignConsumed(nextAfter.id());
            activateInjectedAfterNode(
                    tenantId, inst.processInstanceId(), nextAfter,
                    Long.toUnsignedString(queueOwnerNodeId) + "::" + resumeFrom, now);
            mapper.updateInstanceState(tenantId, inst.processInstanceId(), "IN_PROGRESS", toJson(vars), toJson(completedFlows), null);
            return new TaskOperationResult(
                    inst.processInstanceId(), inst.businessKey(), task.activityId(), task.activityName(), false, "IN_PROGRESS");
        }

        // Determine where to advance from (normal node or injected after-add-sign resuming original node)
        String advanceSource = resumeFrom;
        boolean completed = advanceFromActivity(
                tenantId, inst.processInstanceId(), inst.businessKey(), graph, advanceSource,
                vars, completedFlows, operatorUserId, now);
        return new TaskOperationResult(
                inst.processInstanceId(), inst.businessKey(), task.activityId(), task.activityName(),
                completed, completed ? "APPROVED" : "IN_PROGRESS");
    }

    @Override
    public TaskOperationResult rejectTask(long tenantId, String taskId, long operatorUserId, String comment) {
        NativeTaskRow task = requirePendingTask(tenantId, taskId);
        NativeInstanceRow inst = requireInstance(tenantId, task.processInstanceId());
        Instant now = clock.instant();

        if (mapper.completeTask(tenantId, taskId, "REJECTED", comment, now, task.version()) != 1) {
            throw new IllegalStateException("IAM_APPROVAL_CONCURRENT_MODIFICATION: task already processed");
        }

        NativeNodeInstanceRow node = mapper.selectNodeInstanceById(tenantId, task.nodeInstanceId());
        int newRejected = node.rejectedCount() + 1;
        CountersignDecisionEvaluator.Outcome outcome = countersignEvaluator.evaluate(
                ApprovalMode.valueOf(node.approvalMode()),
                node.quorumThreshold(),
                node.totalTasks(),
                node.approvedCount(),
                newRejected);

        if (outcome == CountersignDecisionEvaluator.Outcome.PENDING) {
            mapper.updateNodeInstanceCountsAndStatus(tenantId, node.id(), node.approvedCount(), newRejected, "ACTIVE", null);
            return new TaskOperationResult(
                    inst.processInstanceId(), inst.businessKey(), task.activityId(), task.activityName(), false, "IN_PROGRESS");
        }

        mapper.updateNodeInstanceCountsAndStatus(tenantId, node.id(), node.approvedCount(), newRejected, "REJECTED", now);
        mapper.cancelPendingTasksByPid(tenantId, inst.processInstanceId(), "AUTO_CANCELLED", now);

        Map<String, Object> vars = parseVariables(inst.variablesJson());
        vars.put("decision", "REJECTED");
        vars.put("approved", Boolean.FALSE);
        vars.put("rejected", Boolean.TRUE);
        mapper.updateInstanceState(tenantId, inst.processInstanceId(), "REJECTED", toJson(vars), inst.completedFlowsJson(), now);

        return new TaskOperationResult(
                inst.processInstanceId(), inst.businessKey(), task.activityId(), task.activityName(), true, "REJECTED");
    }

    @Override
    public List<ReturnableNode> listReturnableNodes(long tenantId, String taskId) {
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

    @Override
    public TaskOperationResult returnTask(
            long tenantId,
            String taskId,
            long operatorUserId,
            ReturnTargetType targetType,
            String targetActivityId,
            String comment) {
        NativeTaskRow task = requirePendingTask(tenantId, taskId);
        NativeInstanceRow inst = requireInstance(tenantId, task.processInstanceId());
        NativeDefinitionRow def = mapper.selectDefinitionById(inst.processDefId());
        NativeBpmnGraph graph = graphParser.parse(def.bpmnXml());
        Instant now = clock.instant();

        Map<String, Object> vars = parseVariables(inst.variablesJson());
        Set<String> completedFlows = parseFlowSet(inst.completedFlowsJson());

        if (targetType == ReturnTargetType.APPLICANT) {
            String reviseNodeId = graph.findApplicantReviseActivityId();
            String applicantStr = Long.toUnsignedString(inst.applicantUserId());
            vars.put("returnedForRevision", Boolean.TRUE);
            vars.put("returnFromActivityId", task.activityId());

            if (reviseNodeId != null) {
                mapper.cancelActiveNodesByPid(tenantId, inst.processInstanceId(), "RETURNED", now);
                mapper.cancelPendingTasksByPid(tenantId, inst.processInstanceId(), "RETURNED", now);
                activateUserTaskNode(tenantId, inst.processInstanceId(), graph.node(reviseNodeId), vars, now);
            } else {
                mapper.updateTaskAssigneeAndDelegation(
                        tenantId, taskId, applicantStr, task.assigneeUserId(), "RETURNED_REVISION", task.version());
            }
            mapper.updateInstanceState(
                    tenantId, inst.processInstanceId(), "RETURNED_FOR_REVISION", toJson(vars), toJson(completedFlows), null);
            return new TaskOperationResult(
                    inst.processInstanceId(), inst.businessKey(), task.activityId(), task.activityName(), false, "RETURNED_FOR_REVISION");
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

        NativeBpmnGraph.GraphNode targetNode = graph.node(resolvedTarget);
        if (targetNode == null) {
            throw new IllegalStateException("IAM_APPROVAL_ACTION_NOT_ALLOWED: target node not found in BPMN graph");
        }

        mapper.cancelActiveNodesByPid(tenantId, inst.processInstanceId(), "RETURNED", now);
        mapper.cancelPendingTasksByPid(tenantId, inst.processInstanceId(), "RETURNED", now);
        activateUserTaskNode(tenantId, inst.processInstanceId(), targetNode, vars, now);
        mapper.updateInstanceState(tenantId, inst.processInstanceId(), "IN_PROGRESS", toJson(vars), toJson(completedFlows), null);

        return new TaskOperationResult(
                inst.processInstanceId(), inst.businessKey(), task.activityId(), task.activityName(), false, "IN_PROGRESS");
    }

    @Override
    public TaskOperationResult resubmitReturnedProcess(
            long tenantId,
            String processInstanceId,
            long applicantUserId,
            String justification,
            int durationHours) {
        NativeInstanceRow inst = requireInstance(tenantId, processInstanceId);
        String applicantStr = Long.toUnsignedString(applicantUserId);
        List<NativeTaskRow> pending = mapper.selectPendingTasksByPid(tenantId, processInstanceId);
        NativeTaskRow reviseTask = pending.stream()
                .filter(t -> applicantStr.equals(t.assigneeUserId()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("IAM_APPROVAL_INVALID_STATUS: no active revision task for applicant"));

        Instant now = clock.instant();
        Map<String, Object> vars = parseVariables(inst.variablesJson());
        Set<String> completedFlows = parseFlowSet(inst.completedFlowsJson());
        vars.put("justification", justification);
        vars.put("durationHours", durationHours);
        vars.put("riskLevel", durationHours > 168 ? "HIGH" : "NORMAL");
        vars.put("returnedForRevision", Boolean.FALSE);

        NativeDefinitionRow def = mapper.selectDefinitionById(inst.processDefId());
        NativeBpmnGraph graph = graphParser.parse(def.bpmnXml());
        String reviseNodeId = graph.findApplicantReviseActivityId();

        if (reviseNodeId != null && reviseNodeId.equals(reviseTask.activityId())) {
            mapper.completeTask(tenantId, reviseTask.taskId(), "APPROVED", justification, now, reviseTask.version());
            NativeNodeInstanceRow node = mapper.selectNodeInstanceById(tenantId, reviseTask.nodeInstanceId());
            mapper.updateNodeInstanceCountsAndStatus(tenantId, node.id(), 1, 0, "APPROVED", now);
            advanceFromActivity(tenantId, processInstanceId, inst.businessKey(), graph, reviseNodeId, vars, completedFlows, applicantUserId, now);
        } else {
            String restoreAssignee = reviseTask.ownerUserId() != null ? reviseTask.ownerUserId() : applicantStr;
            mapper.updateTaskAssigneeAndDelegation(
                    tenantId, reviseTask.taskId(), restoreAssignee, restoreAssignee, null, reviseTask.version());
            mapper.updateInstanceState(tenantId, processInstanceId, "IN_PROGRESS", toJson(vars), toJson(completedFlows), null);
        }

        return new TaskOperationResult(
                processInstanceId, inst.businessKey(), reviseTask.activityId(), reviseTask.activityName(), false, "IN_PROGRESS");
    }

    @Override
    public void transferTask(long tenantId, String taskId, long operatorUserId, long targetUserId, String comment) {
        NativeTaskRow task = requirePendingTask(tenantId, taskId);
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
        NativeTaskRow task = requirePendingTask(tenantId, taskId);
        if (mode == AddSignMode.BEFORE) {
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
        NativeInstanceRow inst = mapper.selectInstanceByPid(tenantId, processInstanceId);
        if (inst == null) {
            return;
        }
        Instant now = clock.instant();
        mapper.cancelActiveNodesByPid(tenantId, processInstanceId, "CANCELLED", now);
        mapper.cancelPendingTasksByPid(tenantId, processInstanceId, "CANCELLED", now);
        mapper.updateInstanceState(tenantId, processInstanceId, "CANCELLED", inst.variablesJson(), inst.completedFlowsJson(), now);
    }

    @Override
    public String getProcessBpmnXml(String processDefinitionId) {
        NativeDefinitionRow def = mapper.selectDefinitionById(processDefinitionId);
        return def == null ? "" : def.bpmnXml();
    }

    @Override
    public WorkflowHighlightData getHighlightData(long tenantId, String processInstanceId) {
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

        Set<String> flows = inst == null ? Set.of() : parseFlowSet(inst.completedFlowsJson());
        return new WorkflowHighlightData(
                List.copyOf(completed), List.copyOf(active), List.copyOf(rejected), List.copyOf(flows));
    }

    @Override
    public List<ApprovalNodeExtension> inspectProcessNodes(long tenantId, String processDefinitionKey) {
        NativeDefinitionRow def = mapper.selectLatestDefinitionByKey(tenantId, processDefinitionKey);
        if (def == null) {
            return List.of();
        }
        return graphParser.parse(def.bpmnXml()).approvalAndCcNodes();
    }

    // ===== Internal Graph Traversal Engine =====

    private boolean advanceFromActivity(
            long tenantId,
            String processInstanceId,
            String businessKey,
            NativeBpmnGraph graph,
            String currentActivityId,
            Map<String, Object> vars,
            Set<String> completedFlows,
            long operatorUserId,
            Instant now) {
        String cursorId = currentActivityId;
        for (int hop = 0; hop < MAX_GRAPH_HOPS; hop++) {
            NativeBpmnGraph.GraphFlow nextFlow = selectOutgoingFlow(graph, cursorId, vars);
            if (nextFlow == null) {
                // Reached end of path -> complete process as APPROVED
                mapper.updateInstanceState(tenantId, processInstanceId, "APPROVED", toJson(vars), toJson(completedFlows), now);
                return true;
            }
            completedFlows.add(nextFlow.id());
            NativeBpmnGraph.GraphNode target = graph.node(nextFlow.targetRef());
            if (target == null || target.kind() == NativeBpmnGraph.NodeKind.END) {
                mapper.updateInstanceState(tenantId, processInstanceId, "APPROVED", toJson(vars), toJson(completedFlows), now);
                return true;
            }
            if (target.kind() == NativeBpmnGraph.NodeKind.EXCLUSIVE_GATEWAY) {
                cursorId = target.id();
                continue;
            }
            if (target.kind() == NativeBpmnGraph.NodeKind.CC_TASK) {
                ApprovalNodeExtension ext = target.extension();
                String ccCfg = ext != null ? (ext.ccConfigJson() != null ? ext.ccConfigJson() : ext.assigneeConfigJson()) : null;
                recordCc(tenantId, processInstanceId, businessKey, target.id(), target.name(), operatorUserId, ccCfg, now);
                long ccNodeId = idGenerator.nextId();
                mapper.insertNodeInstance(ccNodeId, tenantId, processInstanceId, target.id(), target.name(),
                        "CC", "OR_SIGN", 1, 0, null, "APPROVED", 1, now);
                cursorId = target.id();
                continue;
            }
            if (target.kind() == NativeBpmnGraph.NodeKind.USER_TASK) {
                activateUserTaskNode(tenantId, processInstanceId, target, vars, now);
                mapper.updateInstanceState(tenantId, processInstanceId, "IN_PROGRESS", toJson(vars), toJson(completedFlows), null);
                return false;
            }
        }
        throw new IllegalStateException("IAM_WORKFLOW_CYCLE_DETECTED: exceeded max graph traversal hops");
    }

    private NativeBpmnGraph.GraphFlow selectOutgoingFlow(
            NativeBpmnGraph graph,
            String sourceActivityId,
            Map<String, Object> vars) {
        List<NativeBpmnGraph.GraphFlow> flows = graph.outgoing(sourceActivityId);
        if (flows.isEmpty()) {
            return null;
        }
        NativeBpmnGraph.GraphFlow defaultFlow = null;
        for (NativeBpmnGraph.GraphFlow flow : flows) {
            if (flow.conditionExpression() == null || flow.conditionExpression().isBlank()) {
                if (defaultFlow == null) {
                    defaultFlow = flow;
                }
            } else if (conditionEvaluator.evaluate(flow.conditionExpression(), vars)) {
                return flow;
            }
        }
        return defaultFlow;
    }

    private void activateUserTaskNode(
            long tenantId,
            String processInstanceId,
            NativeBpmnGraph.GraphNode node,
            Map<String, Object> vars,
            Instant now) {
        ApprovalNodeExtension ext = node.extension() != null
                ? node.extension()
                : ApprovalNodeExtension.defaultFor(node.id(), node.name());
        long applicantUserId = toLong(vars.get("applicantUserIdLong"), toLong(vars.get("applicantUserId"), 0L));
        Long applicantDeptId = toNullableLong(vars.get("applicantDepartmentId"));
        long targetId = toLong(vars.get("targetId"), 0L);

        List<String> approvers = assigneeResolver.resolveApprovers(
                tenantId, ext, node.staticAssignee(), applicantUserId, applicantDeptId, targetId);

        Integer maxRound = mapper.selectMaxLoopRound(tenantId, processInstanceId, node.id());
        int round = (maxRound == null ? 0 : maxRound) + 1;

        long nodeInstId = idGenerator.nextId();
        mapper.insertNodeInstance(
                nodeInstId, tenantId, processInstanceId, node.id(), node.name(),
                ext.nodeType(), ext.approvalMode().name(), ext.quorumThreshold(),
                approvers.size(), null, "ACTIVE", round, now);

        Instant dueAt = (node.timeoutHours() != null && node.timeoutHours() > 0)
                ? now.plus(java.time.Duration.ofHours(node.timeoutHours()))
                : null;
        String timeoutAction = dueAt != null
                ? (node.timeoutAction() == null || node.timeoutAction().isBlank() ? "REMIND" : node.timeoutAction())
                : null;

        for (String assignee : approvers) {
            long tid = idGenerator.nextId();
            String taskId = "nt-" + tid;
            mapper.insertTask(
                    tid, tenantId, taskId, processInstanceId, nodeInstId,
                    node.id(), node.name(), assignee, null, null, "NORMAL", "PENDING", now);
            if (dueAt != null) {
                mapper.updateTaskDeadline(tenantId, taskId, dueAt, timeoutAction);
            }
        }
    }

    private void activateInjectedAfterNode(
            long tenantId,
            String processInstanceId,
            NativeAfterAddSignRow afterRow,
            String resumeFromActivityId,
            Instant now) {
        long nodeInstId = idGenerator.nextId();
        mapper.insertNodeInstance(
                nodeInstId, tenantId, processInstanceId,
                afterRow.injectedActivityId(), afterRow.injectedName(),
                "APPROVAL", ApprovalMode.OR_SIGN.name(), 1, 1,
                resumeFromActivityId, "ACTIVE", 1, now);
        long tid = idGenerator.nextId();
        mapper.insertTask(
                tid, tenantId, "nt-" + tid, processInstanceId, nodeInstId,
                afterRow.injectedActivityId(), afterRow.injectedName(),
                afterRow.assigneeUserId(), null, null, "AFTER_ADD_SIGN", "PENDING", now);
    }

    private void recordCc(
            long tenantId,
            String processInstanceId,
            String businessKey,
            String activityId,
            String activityName,
            long operatorUserId,
            String ccConfigJson,
            Instant now) {
        if (ccConfigJson == null || ccConfigJson.isBlank()) {
            return;
        }
        Set<Long> ccUsers = assigneeResolver.resolveUsersFromConfigJson(tenantId, ccConfigJson);
        for (Long ccUserId : ccUsers) {
            ccRepository.save(new WorkflowCcRecord(
                    idGenerator.nextId(), tenantId, processInstanceId, businessKey,
                    activityId, activityName, ccUserId, "UNREAD", null, now));
            actionLogRepository.save(new WorkflowActionLog(
                    idGenerator.nextId(), tenantId, processInstanceId, businessKey,
                    null, activityId, activityName, "CC", operatorUserId, ccUserId, "抄送知会", null, now));
        }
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

    private NativeTaskRow requirePendingTask(long tenantId, String taskId) {
        NativeTaskRow task = mapper.selectTaskByTaskId(tenantId, taskId);
        if (task == null || !"PENDING".equals(task.status())) {
            throw new IllegalArgumentException("Approval task not found or already completed: " + taskId);
        }
        return task;
    }

    private NativeInstanceRow requireInstance(long tenantId, String processInstanceId) {
        NativeInstanceRow inst = mapper.selectInstanceByPid(tenantId, processInstanceId);
        if (inst == null) {
            throw new IllegalArgumentException("Workflow instance not found: " + processInstanceId);
        }
        return inst;
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return "{}";
        }
    }

    private Map<String, Object> parseVariables(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<LinkedHashMap<String, Object>>() {});
        } catch (Exception ex) {
            return new LinkedHashMap<>();
        }
    }

    private Set<String> parseFlowSet(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashSet<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<LinkedHashSet<String>>() {});
        } catch (Exception ex) {
            return new LinkedHashSet<>();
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

    private static Long toNullableLong(Object val) {
        if (val == null) {
            return null;
        }
        long v = toLong(val, -1L);
        return v > 0 ? v : null;
    }
}
