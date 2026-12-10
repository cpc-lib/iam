package com.enterprise.iam.workflow.domain.model;

import java.util.List;
import java.util.Map;
import java.util.Objects;

public record NativeBpmnGraph(
        String processId,
        String processName,
        String startActivityId,
        Map<String, GraphNode> nodes,
        Map<String, List<GraphFlow>> outgoingFlows) {

    public NativeBpmnGraph {
        Objects.requireNonNull(processId, "processId must not be null");
        Objects.requireNonNull(startActivityId, "startActivityId must not be null");
        nodes = Map.copyOf(nodes);
        outgoingFlows = Map.copyOf(outgoingFlows);
    }

    public List<GraphFlow> outgoing(String activityId) {
        return outgoingFlows.getOrDefault(activityId, List.of());
    }

    public GraphNode node(String activityId) {
        return nodes.get(activityId);
    }

    public List<ApprovalNodeExtension> approvalAndCcNodes() {
        return nodes.values().stream()
                .filter(n -> n.kind() == NodeKind.USER_TASK || n.kind() == NodeKind.CC_TASK)
                .map(GraphNode::extension)
                .toList();
    }

    public String findApplicantReviseActivityId() {
        return nodes.values().stream()
                .filter(n -> n.kind() == NodeKind.USER_TASK
                        && n.extension() != null
                        && "APPLICANT_REVISE".equalsIgnoreCase(n.extension().nodeType()))
                .map(GraphNode::id)
                .findFirst()
                .orElse(null);
    }

    public enum NodeKind {
        START,
        USER_TASK,
        CC_TASK,
        EXCLUSIVE_GATEWAY,
        END
    }

    public record GraphNode(
            String id,
            String name,
            NodeKind kind,
            String staticAssignee,
            ApprovalNodeExtension extension,
            Integer timeoutHours,
            String timeoutAction) {

        public GraphNode(
                String id,
                String name,
                NodeKind kind,
                String staticAssignee,
                ApprovalNodeExtension extension) {
            this(id, name, kind, staticAssignee, extension, null, null);
        }
    }

    public record GraphFlow(
            String id,
            String sourceRef,
            String targetRef,
            String conditionExpression) {
    }
}
