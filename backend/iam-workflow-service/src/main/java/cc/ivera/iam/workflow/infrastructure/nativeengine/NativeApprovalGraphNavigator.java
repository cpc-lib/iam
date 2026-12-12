package cc.ivera.iam.workflow.infrastructure.nativeengine;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.workflow.application.port.out.WorkflowActionLogRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowCcRepository;
import cc.ivera.iam.workflow.domain.model.ApprovalMode;
import cc.ivera.iam.workflow.domain.model.ApprovalNodeExtension;
import cc.ivera.iam.workflow.domain.model.NativeBpmnGraph;
import cc.ivera.iam.workflow.domain.model.WorkflowActionLog;
import cc.ivera.iam.workflow.domain.model.WorkflowCcRecord;
import cc.ivera.iam.workflow.domain.service.NativeConditionEvaluator;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper.NativeAfterAddSignRow;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Traversal and activation engine of the native approval graph: walks BPMN flows (exclusive gateways,
 * CC tasks, end events), materialises node instances and assessment tasks, and records CC/action logs.
 */
final class NativeApprovalGraphNavigator {

    private static final int MAX_GRAPH_HOPS = 64;

    private final NativeEnginePersistenceMapper mapper;
    private final NativeConditionEvaluator conditionEvaluator;
    private final NativeAssigneeResolver assigneeResolver;
    private final WorkflowCcRepository ccRepository;
    private final WorkflowActionLogRepository actionLogRepository;
    private final PositiveIdGenerator idGenerator;
    private final NativeEngineJsonCodec codec;

    NativeApprovalGraphNavigator(
            NativeEnginePersistenceMapper mapper,
            NativeConditionEvaluator conditionEvaluator,
            NativeAssigneeResolver assigneeResolver,
            WorkflowCcRepository ccRepository,
            WorkflowActionLogRepository actionLogRepository,
            PositiveIdGenerator idGenerator,
            NativeEngineJsonCodec codec) {
        this.mapper = Objects.requireNonNull(mapper);
        this.conditionEvaluator = Objects.requireNonNull(conditionEvaluator);
        this.assigneeResolver = Objects.requireNonNull(assigneeResolver);
        this.ccRepository = Objects.requireNonNull(ccRepository);
        this.actionLogRepository = Objects.requireNonNull(actionLogRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.codec = Objects.requireNonNull(codec);
    }

    boolean advanceFromActivity(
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
                mapper.updateInstanceState(
                        tenantId, processInstanceId, "APPROVED", codec.toJson(vars), codec.toJson(completedFlows), now);
                return true;
            }
            completedFlows.add(nextFlow.id());
            NativeBpmnGraph.GraphNode target = graph.node(nextFlow.targetRef());
            if (target == null || target.kind() == NativeBpmnGraph.NodeKind.END) {
                mapper.updateInstanceState(
                        tenantId, processInstanceId, "APPROVED", codec.toJson(vars), codec.toJson(completedFlows), now);
                return true;
            }
            if (target.kind() == NativeBpmnGraph.NodeKind.EXCLUSIVE_GATEWAY) {
                cursorId = target.id();
                continue;
            }
            if (target.kind() == NativeBpmnGraph.NodeKind.CC_TASK) {
                ApprovalNodeExtension ext = target.extension();
                String ccCfg = ext != null
                        ? (ext.ccConfigJson() != null ? ext.ccConfigJson() : ext.assigneeConfigJson())
                        : null;
                recordCc(tenantId, processInstanceId, businessKey, target.id(), target.name(), operatorUserId, ccCfg, now);
                long ccNodeId = idGenerator.nextId();
                mapper.insertNodeInstance(ccNodeId, tenantId, processInstanceId, target.id(), target.name(),
                        "CC", "OR_SIGN", 1, 0, null, "APPROVED", 1, now);
                cursorId = target.id();
                continue;
            }
            if (target.kind() == NativeBpmnGraph.NodeKind.USER_TASK) {
                activateUserTaskNode(tenantId, processInstanceId, target, vars, now);
                mapper.updateInstanceState(
                        tenantId, processInstanceId, "IN_PROGRESS", codec.toJson(vars), codec.toJson(completedFlows), null);
                return false;
            }
        }
        throw new IllegalStateException("IAM_WORKFLOW_CYCLE_DETECTED: exceeded max graph traversal hops");
    }

    void activateUserTaskNode(
            long tenantId,
            String processInstanceId,
            NativeBpmnGraph.GraphNode node,
            Map<String, Object> vars,
            Instant now) {
        ApprovalNodeExtension ext = node.extension() != null
                ? node.extension()
                : ApprovalNodeExtension.defaultFor(node.id(), node.name());
        long applicantUserId = NativeEngineJsonCodec.toLong(
                vars.get("applicantUserIdLong"),
                NativeEngineJsonCodec.toLong(vars.get("applicantUserId"), 0L));
        Long applicantDeptId = NativeEngineJsonCodec.toNullableLong(vars.get("applicantDepartmentId"));
        long targetId = NativeEngineJsonCodec.toLong(vars.get("targetId"), 0L);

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
                ? now.plus(Duration.ofHours(node.timeoutHours()))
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

    void activateInjectedAfterNode(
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

    void recordCc(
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
}
