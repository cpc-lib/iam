package cc.ivera.iam.workflow.infrastructure.nativeengine;

import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort.DeploymentResult;
import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort.StartedProcessResult;
import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort.TaskOperationResult;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.workflow.domain.model.ApprovalMode;
import cc.ivera.iam.workflow.domain.model.NativeBpmnGraph;
import cc.ivera.iam.workflow.domain.service.CountersignDecisionEvaluator;
import cc.ivera.iam.workflow.domain.service.NativeBpmnGraphParser;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeAfterAddSignRow;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeDefinitionRow;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeInstanceRow;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeNodeInstanceRow;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeTaskRow;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Forward lifecycle commands of the native approval engine: deployment, process start, approval,
 * rejection and cancellation, including countersign arbitration and after-add-sign resumption.
 */
final class NativeApprovalLifecycleEngine {

    private final NativeEnginePersistenceMapper mapper;
    private final NativeBpmnGraphParser graphParser;
    private final CountersignDecisionEvaluator countersignEvaluator;
    private final PositiveIdGenerator idGenerator;
    private final NativeEngineJsonCodec codec;
    private final NativeApprovalEngineQueries queries;
    private final NativeApprovalGraphNavigator navigator;
    private final Clock clock;

    NativeApprovalLifecycleEngine(
            NativeEnginePersistenceMapper mapper,
            NativeBpmnGraphParser graphParser,
            CountersignDecisionEvaluator countersignEvaluator,
            PositiveIdGenerator idGenerator,
            NativeEngineJsonCodec codec,
            NativeApprovalEngineQueries queries,
            NativeApprovalGraphNavigator navigator,
            Clock clock) {
        this.mapper = Objects.requireNonNull(mapper);
        this.graphParser = Objects.requireNonNull(graphParser);
        this.countersignEvaluator = Objects.requireNonNull(countersignEvaluator);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.codec = Objects.requireNonNull(codec);
        this.queries = Objects.requireNonNull(queries);
        this.navigator = Objects.requireNonNull(navigator);
        this.clock = Objects.requireNonNull(clock);
    }

    DeploymentResult deployBpmn(long tenantId, String modelKey, String modelName, String bpmnXml) {
        NativeBpmnGraph graph = graphParser.parse(bpmnXml);
        String defKey = graph.processId();
        Integer maxVer = mapper.selectMaxDefinitionVersion(tenantId, defKey);
        int nextVer = (maxVer == null ? 0 : maxVer) + 1;

        long id = idGenerator.nextId();
        String deploymentId = "native-dep-" + id;
        String processDefId = defKey + ":" + nextVer + ":" + id;
        mapper.insertDefinition(
                id, tenantId, processDefId, defKey, modelName, nextVer, deploymentId, bpmnXml, clock.instant());
        return new DeploymentResult(deploymentId, processDefId, defKey, nextVer);
    }

    StartedProcessResult startProcessByKey(
            long tenantId,
            String processDefinitionKey,
            String businessKey,
            Map<String, Object> variables) {
        NativeDefinitionRow def = mapper.selectLatestDefinitionByKey(tenantId, processDefinitionKey);
        if (def == null) {
            throw new IllegalStateException(
                    "IAM_APPROVAL_WORKFLOW_NOT_CONFIGURED: no native definition deployed for " + processDefinitionKey);
        }
        NativeBpmnGraph graph = graphParser.parse(def.bpmnXml());
        Instant now = clock.instant();
        long instRowId = idGenerator.nextId();
        String pid = "native-pi-" + instRowId;

        Map<String, Object> vars = new LinkedHashMap<>(variables);
        long applicantUserId = NativeEngineJsonCodec.toLong(
                vars.get("applicantUserIdLong"), NativeEngineJsonCodec.toLong(vars.get("applicantUserId"), 0L));
        Set<String> completedFlows = new LinkedHashSet<>();

        mapper.insertInstance(
                instRowId, tenantId, pid, def.processDefId(), def.processDefKey(), def.defVersion(),
                businessKey, applicantUserId, "IN_PROGRESS",
                codec.toJson(vars), codec.toJson(completedFlows), now);

        // Advance from startEvent to first interactive userTask (or endEvent)
        navigator.advanceFromActivity(
                tenantId, pid, businessKey, graph, graph.startActivityId(), vars, completedFlows, applicantUserId, now);

        return new StartedProcessResult(pid, def.processDefId(), def.processDefKey(), def.defVersion());
    }

    TaskOperationResult approveTask(long tenantId, String taskId, long operatorUserId, String comment) {
        NativeTaskRow task = queries.requirePendingTask(tenantId, taskId);
        NativeInstanceRow inst = queries.requireInstance(tenantId, task.processInstanceId());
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
            if (mapper.updateNodeInstanceCountsAndStatus(
                    tenantId, node.id(), newApproved, node.rejectedCount(), "ACTIVE", null) != 1) {
                throw new IllegalStateException("IAM_APPROVAL_CONCURRENT_MODIFICATION: node already finalized");
            }
            return new TaskOperationResult(
                    inst.processInstanceId(), inst.businessKey(), task.activityId(), task.activityName(), false, "IN_PROGRESS");
        }

        // Node completed (APPROVED)
        if (mapper.updateNodeInstanceCountsAndStatus(
                tenantId, node.id(), newApproved, node.rejectedCount(), "APPROVED", now) != 1) {
            throw new IllegalStateException("IAM_APPROVAL_CONCURRENT_MODIFICATION: node already finalized");
        }
        mapper.cancelPendingTasksByNode(tenantId, node.id(), "AUTO_CANCELLED", now);

        NativeDefinitionRow def = mapper.selectDefinitionById(inst.processDefId());
        NativeBpmnGraph graph = graphParser.parse(def.bpmnXml());
        Map<String, Object> vars = codec.parseVariables(inst.variablesJson());
        Set<String> completedFlows = codec.parseFlowSet(inst.completedFlowsJson());

        vars.put("decision", "APPROVED");
        vars.put("approved", Boolean.TRUE);
        vars.put("rejected", Boolean.FALSE);
        vars.put("lastApproverUserId", operatorUserId);
        vars.put("lastComment", comment);

        // Node-level CC
        NativeBpmnGraph.GraphNode graphNode = graph.node(node.activityId());
        if (graphNode != null && graphNode.extension() != null && graphNode.extension().ccConfigJson() != null) {
            navigator.recordCc(tenantId, inst.processInstanceId(), inst.businessKey(), node.activityId(), node.activityName(),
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
            navigator.activateInjectedAfterNode(
                    tenantId, inst.processInstanceId(), nextAfter,
                    Long.toUnsignedString(queueOwnerNodeId) + "::" + resumeFrom, now);
            mapper.updateInstanceState(
                    tenantId, inst.processInstanceId(), "IN_PROGRESS",
                    codec.toJson(vars), codec.toJson(completedFlows), null);
            return new TaskOperationResult(
                    inst.processInstanceId(), inst.businessKey(), task.activityId(), task.activityName(), false, "IN_PROGRESS");
        }

        // Determine where to advance from (normal node or injected after-add-sign resuming original node)
        String advanceSource = resumeFrom;
        boolean completed = navigator.advanceFromActivity(
                tenantId, inst.processInstanceId(), inst.businessKey(), graph, advanceSource,
                vars, completedFlows, operatorUserId, now);
        return new TaskOperationResult(
                inst.processInstanceId(), inst.businessKey(), task.activityId(), task.activityName(),
                completed, completed ? "APPROVED" : "IN_PROGRESS");
    }

    TaskOperationResult rejectTask(long tenantId, String taskId, long operatorUserId, String comment) {
        NativeTaskRow task = queries.requirePendingTask(tenantId, taskId);
        NativeInstanceRow inst = queries.requireInstance(tenantId, task.processInstanceId());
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
            if (mapper.updateNodeInstanceCountsAndStatus(
                    tenantId, node.id(), node.approvedCount(), newRejected, "ACTIVE", null) != 1) {
                throw new IllegalStateException("IAM_APPROVAL_CONCURRENT_MODIFICATION: node already finalized");
            }
            return new TaskOperationResult(
                    inst.processInstanceId(), inst.businessKey(), task.activityId(), task.activityName(), false, "IN_PROGRESS");
        }

        if (mapper.updateNodeInstanceCountsAndStatus(
                tenantId, node.id(), node.approvedCount(), newRejected, "REJECTED", now) != 1) {
            throw new IllegalStateException("IAM_APPROVAL_CONCURRENT_MODIFICATION: node already finalized");
        }
        mapper.cancelPendingTasksByPid(tenantId, inst.processInstanceId(), "AUTO_CANCELLED", now);

        Map<String, Object> vars = codec.parseVariables(inst.variablesJson());
        vars.put("decision", "REJECTED");
        vars.put("approved", Boolean.FALSE);
        vars.put("rejected", Boolean.TRUE);
        mapper.updateInstanceState(
                tenantId, inst.processInstanceId(), "REJECTED",
                codec.toJson(vars), inst.completedFlowsJson(), now);

        return new TaskOperationResult(
                inst.processInstanceId(), inst.businessKey(), task.activityId(), task.activityName(), true, "REJECTED");
    }

    void cancelProcess(long tenantId, String processInstanceId, long operatorUserId, String reason) {
        NativeInstanceRow inst = mapper.selectInstanceByPid(tenantId, processInstanceId);
        if (inst == null) {
            return;
        }
        Instant now = clock.instant();
        mapper.cancelActiveNodesByPid(tenantId, processInstanceId, "CANCELLED", now);
        mapper.cancelPendingTasksByPid(tenantId, processInstanceId, "CANCELLED", now);
        mapper.updateInstanceState(
                tenantId, processInstanceId, "CANCELLED",
                inst.variablesJson(), inst.completedFlowsJson(), now);
    }
}
