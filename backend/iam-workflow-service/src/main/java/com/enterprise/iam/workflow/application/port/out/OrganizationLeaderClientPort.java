package com.enterprise.iam.workflow.application.port.out;

import java.util.List;

public interface OrganizationLeaderClientPort {

    List<LeaderChainNode> getLeaderChain(long tenantId, long departmentId, int maxLevel);

    List<Long> getActiveTeamMembers(long tenantId, long teamId);

    record LeaderChainNode(
            int level,
            long departmentId,
            String orgCode,
            String orgName,
            Long leaderUserId) {
    }
}
