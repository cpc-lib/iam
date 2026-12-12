package cc.ivera.iam.workflow.infrastructure.nativeengine;

import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort.ReturnableNode;
import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort.TaskOperationResult;
import cc.ivera.iam.workflow.domain.model.NativeBpmnGraph;
import cc.ivera.iam.workflow.domain.model.ReturnTargetType;
import cc.ivera.iam.workflow.domain.service.NativeBpmnGraphParser;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeDefinitionRow;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeInstanceRow;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeNodeInstanceRow;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeTaskRow;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Backward lifecycle commands of the native approval engine: returning a task to the applicant or a
 * completed prior node, and resubmitting a returned process.
 */
final class NativeApprovalReturnFlow {

    private final NativeEnginePersistenceMapper mapper;
    private final NativeBpmnGraphParser graphParser;
    private final NativeEngineJsonCodec codec;
    private final NativeApprovalEngineQueries queries;
    private final NativeApprovalGraphNavigator navigator;
    private final Clock clock;

    NativeApprovalReturnFlow(
            NativeEnginePersistenceMapper mapper,
            NativeBpmnGraphParser graphParser,
            NativeEngineJsonCodec codec,
            NativeApprovalEngineQueries queries,
            NativeApprovalGraphNavigator navigator,
            Clock clock) {
        this.mapper = Objects.requireNonNull(mapper);
        this.graphParser = Objects.requireNonNull(graphParser);
        this.codec = Objects.requireNonNull(codec);
        this.queries = Objects.requireNonNull(queries);
        this.navigator = Objects.requireNonNull(navigator);
        this.clock = Objects.requireNonNull(clock);
    }

    TaskOperationResult returnTask(
            long tenantId,
            String taskId,
            long operatorUserId,
            ReturnTargetType targetType,
            String targetActivityId,
            String comment) {
        NativeTaskRow task = queries.requirePendingTask(tenantId, taskId);
        NativeInstanceRow inst = queries.requireInstance(tenantId, task.processInstanceId());
        NativeDefinitionRow def = mapper.selectDefinitionById(inst.processDefId());
        NativeBpmnGraph graph = graphParser.parse(def.bpmnXml());
        Instant now = clock.instant();

        Map<String, Object> vars = codec.parseVariables(inst.variablesJson());
        Set<String> completedFlows = codec.parseFlowSet(inst.completedFlowsJson());

        if (targetType == ReturnTargetType.APPLICANT) {
            String reviseNodeId = graph.findApplicantReviseActivityId();
            String applicantStr = Long.toUnsignedString(inst.applicantUserId());
            vars.put("returnedForRevision", Boolean.TRUE);
            vars.put("returnFromActivityId", task.activityId());

            if (reviseNodeId != null) {
                mapper.cancelActiveNodesByPid(tenantId, inst.processInstanceId(), "RETURNED", now);
                mapper.cancelPendingTasksByPid(tenantId, inst.processInstanceId(), "RETURNED", now);
                navigator.activateUserTaskNode(tenantId, inst.processInstanceId(), graph.node(reviseNodeId), vars, now);
            } else {
                int updated = mapper.updateTaskAssigneeAndDelegation(
                        tenantId, taskId, applicantStr, task.assigneeUserId(), "RETURNED_REVISION", task.version());
                if (updated != 1) {
                    throw new IllegalStateException("IAM_APPROVAL_CONCURRENT_MODIFICATION: task version conflict on return");
                }
            }
            mapper.updateInstanceState(
                    tenantId, inst.processInstanceId(), "RETURNED_FOR_REVISION",
                    codec.toJson(vars), codec.toJson(completedFlows), null);
            return new TaskOperationResult(
                    inst.processInstanceId(), inst.businessKey(), task.activityId(), task.activityName(),
                    false, "RETURNED_FOR_REVISION");
        }

        List<ReturnableNode> returnables = queries.listReturnableNodes(tenantId, taskId);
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
        navigator.activateUserTaskNode(tenantId, inst.processInstanceId(), targetNode, vars, now);
        mapper.updateInstanceState(
                tenantId, inst.processInstanceId(), "IN_PROGRESS",
                codec.toJson(vars), codec.toJson(completedFlows), null);

        return new TaskOperationResult(
                inst.processInstanceId(), inst.businessKey(), task.activityId(), task.activityName(), false, "IN_PROGRESS");
    }

    TaskOperationResult resubmitReturnedProcess(
            long tenantId,
            String processInstanceId,
            long applicantUserId,
            String justification,
            int durationHours) {
        NativeInstanceRow inst = queries.requireInstance(tenantId, processInstanceId);
        String applicantStr = Long.toUnsignedString(applicantUserId);
        List<NativeTaskRow> pending = mapper.selectPendingTasksByPid(tenantId, processInstanceId);
        NativeTaskRow reviseTask = pending.stream()
                .filter(t -> applicantStr.equals(t.assigneeUserId()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "IAM_APPROVAL_INVALID_STATUS: no active revision task for applicant"));

        Instant now = clock.instant();
        Map<String, Object> vars = codec.parseVariables(inst.variablesJson());
        Set<String> completedFlows = codec.parseFlowSet(inst.completedFlowsJson());
        vars.put("justification", justification);
        vars.put("durationHours", durationHours);
        vars.put("riskLevel", durationHours > 168 ? "HIGH" : "NORMAL");
        vars.put("returnedForRevision", Boolean.FALSE);

        NativeDefinitionRow def = mapper.selectDefinitionById(inst.processDefId());
        NativeBpmnGraph graph = graphParser.parse(def.bpmnXml());
        String reviseNodeId = graph.findApplicantReviseActivityId();

        if (reviseNodeId != null && reviseNodeId.equals(reviseTask.activityId())) {
            if (mapper.completeTask(tenantId, reviseTask.taskId(), "APPROVED", justification, now, reviseTask.version()) != 1) {
                throw new IllegalStateException("IAM_APPROVAL_CONCURRENT_MODIFICATION: revision task already processed");
            }
            NativeNodeInstanceRow node = mapper.selectNodeInstanceById(tenantId, reviseTask.nodeInstanceId());
            if (mapper.updateNodeInstanceCountsAndStatus(tenantId, node.id(), 1, 0, "APPROVED", now) != 1) {
                throw new IllegalStateException("IAM_APPROVAL_CONCURRENT_MODIFICATION: revision node already finalized");
            }
            navigator.advanceFromActivity(
                    tenantId, processInstanceId, inst.businessKey(), graph, reviseNodeId, vars, completedFlows, applicantUserId, now);
        } else {
            String restoreAssignee = reviseTask.ownerUserId() != null ? reviseTask.ownerUserId() : applicantStr;
            if (mapper.updateTaskAssigneeAndDelegation(
                    tenantId, reviseTask.taskId(), restoreAssignee, restoreAssignee, null, reviseTask.version()) != 1) {
                throw new IllegalStateException("IAM_APPROVAL_CONCURRENT_MODIFICATION: revision task already resubmitted");
            }
            mapper.updateInstanceState(
                    tenantId, processInstanceId, "IN_PROGRESS",
                    codec.toJson(vars), codec.toJson(completedFlows), null);
        }

        return new TaskOperationResult(
                processInstanceId, inst.businessKey(), reviseTask.activityId(), reviseTask.activityName(), false, "IN_PROGRESS");
    }
}
