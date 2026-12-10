package com.enterprise.iam.workflow.infrastructure.nativeengine;

import com.enterprise.iam.workflow.application.port.out.IdentityDirectoryClientPort;
import com.enterprise.iam.workflow.application.port.out.OrganizationLeaderClientPort;
import com.enterprise.iam.workflow.domain.model.ApprovalNodeExtension;
import com.enterprise.iam.workflow.domain.model.AssigneeStrategy;
import com.enterprise.iam.workflow.domain.model.EmptyAssigneePolicy;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Resolves eligible approvers for the Native approval engine with anti-self-approval
 * and strict Fail-Closed empty-assignee protection.
 */
public final class NativeAssigneeResolver {

    private final IdentityDirectoryClientPort identityClient;
    private final OrganizationLeaderClientPort organizationClient;
    private final ObjectMapper objectMapper;
    private final boolean strictDirectoryValidation;

    public NativeAssigneeResolver(
            IdentityDirectoryClientPort identityClient,
            OrganizationLeaderClientPort organizationClient,
            ObjectMapper objectMapper) {
        this(identityClient, organizationClient, objectMapper, false);
    }

    public NativeAssigneeResolver(
            IdentityDirectoryClientPort identityClient,
            OrganizationLeaderClientPort organizationClient,
            ObjectMapper objectMapper,
            boolean strictDirectoryValidation) {
        this.identityClient = Objects.requireNonNull(identityClient);
        this.organizationClient = Objects.requireNonNull(organizationClient);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.strictDirectoryValidation = strictDirectoryValidation;
    }

    public List<String> resolveApprovers(
            long tenantId,
            ApprovalNodeExtension ext,
            String staticAssignee,
            long applicantUserId,
            Long applicantDeptId,
            long targetId) {
        if ("APPLICANT_REVISE".equalsIgnoreCase(ext.nodeType())) {
            return List.of(Long.toUnsignedString(applicantUserId));
        }

        Set<Long> resolved = new LinkedHashSet<>();
        if (staticAssignee != null && !staticAssignee.isBlank()) {
            try {
                long uid = Long.parseUnsignedLong(staticAssignee.trim());
                if (uid > 0) {
                    resolved.add(uid);
                }
            } catch (NumberFormatException ignored) {
                // fall through to strategy
            }
        }

        if (resolved.isEmpty()) {
            resolved.addAll(resolveByStrategy(
                    tenantId, ext.assigneeStrategy(), ext.assigneeConfigJson(), applicantDeptId, targetId));
        }

        // Anti-self-approval
        resolved.remove(applicantUserId);

        if (resolved.isEmpty() && ext.emptyAssigneePolicy() == EmptyAssigneePolicy.FALLBACK_APPROVER) {
            Set<Long> fallback = resolveUsersFromConfigJson(tenantId, ext.fallbackConfigJson());
            fallback.remove(applicantUserId);
            resolved.addAll(fallback);
        }

        if (resolved.isEmpty()) {
            throw new IllegalStateException(
                    "IAM_APPROVAL_NO_ELIGIBLE_APPROVER: no eligible approvers resolved for node " + ext.activityId());
        }

        return resolved.stream().map(Long::toUnsignedString).toList();
    }

    public Set<Long> resolveUsersFromConfigJson(long tenantId, String configJson) {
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
            } else if (!strictDirectoryValidation) {
                result.addAll(userIds);
            }
        }
        return result;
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
}
