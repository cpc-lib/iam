package com.enterprise.iam.workflow.infrastructure.flowable;

import com.enterprise.iam.workflow.application.port.out.IdentityDirectoryClientPort;
import com.enterprise.iam.workflow.application.port.out.OrganizationLeaderClientPort;
import com.enterprise.iam.workflow.domain.model.ApprovalNodeExtension;
import com.enterprise.iam.workflow.domain.model.AssigneeStrategy;
import com.enterprise.iam.workflow.domain.model.EmptyAssigneePolicy;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.delegate.DelegateExecution;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Controlled Spring bean ("iamAssigneeResolver") invoked by BPMN multi-instance collection expressions.
 * Enforces anti-self-approval and Fail-Closed empty-assignee blocking.
 */
public class FlowableAssigneeResolverBean {

    private final RepositoryService repositoryService;
    private final IdentityDirectoryClientPort identityClient;
    private final OrganizationLeaderClientPort organizationClient;
    private final ObjectMapper objectMapper;
    private final boolean strictDirectoryValidation;

    public FlowableAssigneeResolverBean(
            RepositoryService repositoryService,
            IdentityDirectoryClientPort identityClient,
            OrganizationLeaderClientPort organizationClient,
            ObjectMapper objectMapper) {
        this(repositoryService, identityClient, organizationClient, objectMapper, false);
    }

    public FlowableAssigneeResolverBean(
            RepositoryService repositoryService,
            IdentityDirectoryClientPort identityClient,
            OrganizationLeaderClientPort organizationClient,
            ObjectMapper objectMapper,
            boolean strictDirectoryValidation) {
        this.repositoryService = Objects.requireNonNull(repositoryService);
        this.identityClient = Objects.requireNonNull(identityClient);
        this.organizationClient = Objects.requireNonNull(organizationClient);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.strictDirectoryValidation = strictDirectoryValidation;
    }

    public List<String> resolve(DelegateExecution execution) {
        String activityId = execution.getCurrentFlowElement() != null
                ? execution.getCurrentFlowElement().getId()
                : execution.getCurrentActivityId();
        long tenantId = toLong(execution.getVariable("tenantId"), 0L);
        long applicantUserId = toLong(execution.getVariable("applicantUserIdLong"),
                toLong(execution.getVariable("applicantUserId"), 0L));
        Long applicantDeptId = toNullableLong(execution.getVariable("applicantDepartmentId"));
        long targetId = toLong(execution.getVariable("targetId"), 0L);

        BpmnModel bpmnModel = repositoryService.getBpmnModel(execution.getProcessDefinitionId());
        ApprovalNodeExtension ext = FlowableBpmnModelHelper.extractNodeExtension(bpmnModel, activityId);

        if ("APPLICANT_REVISE".equalsIgnoreCase(ext.nodeType())) {
            return List.of(Long.toUnsignedString(applicantUserId));
        }

        Set<Long> resolvedIds = resolveByStrategy(
                tenantId, ext.assigneeStrategy(), ext.assigneeConfigJson(), applicantDeptId, targetId);

        // Enforce anti-self-approval
        resolvedIds.remove(applicantUserId);

        if (resolvedIds.isEmpty() && ext.emptyAssigneePolicy() == EmptyAssigneePolicy.FALLBACK_APPROVER) {
            Set<Long> fallbackIds = resolveFallback(tenantId, ext.fallbackConfigJson());
            fallbackIds.remove(applicantUserId);
            resolvedIds.addAll(fallbackIds);
        }

        if (resolvedIds.isEmpty()) {
            throw new IllegalStateException(
                    "IAM_APPROVAL_NO_ELIGIBLE_APPROVER: no eligible approvers resolved for node " + activityId);
        }

        return resolvedIds.stream().map(Long::toUnsignedString).toList();
    }

    public Set<Long> resolveUsersFromConfigJson(long tenantId, String configJson) {
        return resolveFallback(tenantId, configJson);
    }

    private Set<Long> resolveByStrategy(
            long tenantId,
            AssigneeStrategy strategy,
            String configJson,
            Long applicantDeptId,
            long targetId) {
        Set<Long> result = new LinkedHashSet<>();
        JsonNode cfg = parseJson(configJson);

        switch (strategy) {
            case SPECIFIC_USERS -> {
                List<Long> userIds = readLongArray(cfg, "userIds");
                if (!userIds.isEmpty()) {
                    List<IdentityDirectoryClientPort.DirectoryUser> active =
                            identityClient.resolveActiveUsers(tenantId, userIds, null, null);
                    if (active.isEmpty()) {
                        if (!strictDirectoryValidation) {
                            result.addAll(userIds);
                        }
                    } else {
                        for (var u : active) {
                            result.add(u.userId());
                        }
                    }
                }
            }
            case ROLE_MEMBERS -> {
                List<Long> roleIds = readLongArray(cfg, "roleIds");
                if (!roleIds.isEmpty()) {
                    for (var u : identityClient.resolveActiveUsers(tenantId, null, roleIds, null)) {
                        result.add(u.userId());
                    }
                }
            }
            case POSITION_HOLDERS -> {
                List<Long> positionIds = readLongArray(cfg, "positionIds");
                if (!positionIds.isEmpty()) {
                    for (var u : identityClient.resolveActiveUsers(tenantId, null, null, positionIds)) {
                        result.add(u.userId());
                    }
                }
            }
            case DEPT_LEADER -> {
                if (applicantDeptId != null && applicantDeptId > 0) {
                    int deptLevel = cfg.path("deptLevel").asInt(1);
                    if (deptLevel <= 0) {
                        deptLevel = 1;
                    }
                    boolean escalateIfMissing = cfg.path("escalateIfMissing").asBoolean(false);
                    List<OrganizationLeaderClientPort.LeaderChainNode> chain =
                            organizationClient.getLeaderChain(tenantId, applicantDeptId, Math.max(deptLevel + 3, 10));
                    for (var node : chain) {
                        if (node.level() == deptLevel && node.leaderUserId() != null) {
                            result.add(node.leaderUserId());
                            break;
                        }
                        if (escalateIfMissing && node.level() > deptLevel && node.leaderUserId() != null) {
                            result.add(node.leaderUserId());
                            break;
                        }
                    }
                }
            }
            case TEAM_ADMIN -> {
                long teamId = cfg.path("teamId").asLong(targetId);
                if (teamId > 0) {
                    result.addAll(organizationClient.getActiveTeamMembers(tenantId, teamId));
                }
            }
        }
        return result;
    }

    private Set<Long> resolveFallback(long tenantId, String configJson) {
        Set<Long> result = new LinkedHashSet<>();
        if (configJson == null || configJson.isBlank()) {
            return result;
        }
        JsonNode cfg = parseJson(configJson);
        List<Long> userIds = readLongArray(cfg, "userIds");
        List<Long> roleIds = readLongArray(cfg, "roleIds");
        if (!userIds.isEmpty() || !roleIds.isEmpty()) {
            List<IdentityDirectoryClientPort.DirectoryUser> active =
                    identityClient.resolveActiveUsers(tenantId, userIds, roleIds, null);
            if (!active.isEmpty()) {
                for (var u : active) {
                    result.add(u.userId());
                }
            } else {
                result.addAll(userIds);
            }
        }
        return result;
    }

    private JsonNode parseJson(String json) {
        if (json == null || json.isBlank()) {
            return objectMapper.createObjectNode();
        }
        try {
            return objectMapper.readTree(json);
        } catch (Exception ex) {
            return objectMapper.createObjectNode();
        }
    }

    private static List<Long> readLongArray(JsonNode node, String field) {
        List<Long> values = new ArrayList<>();
        JsonNode arr = node.path(field);
        if (arr.isArray()) {
            for (JsonNode item : arr) {
                String txt = item.asText("");
                if (!txt.isBlank()) {
                    try {
                        long v = Long.parseUnsignedLong(txt.trim());
                        if (v > 0) {
                            values.add(v);
                        }
                    } catch (NumberFormatException ignored) {
                        // ignore invalid ids
                    }
                }
            }
        }
        return values;
    }

    private static long toLong(Object value, long fallback) {
        if (value instanceof Number n) {
            return n.longValue();
        }
        if (value instanceof String s && !s.isBlank()) {
            try {
                return Long.parseUnsignedLong(s.trim());
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private static Long toNullableLong(Object value) {
        if (value == null) {
            return null;
        }
        long v = toLong(value, -1L);
        return v > 0 ? v : null;
    }
}
