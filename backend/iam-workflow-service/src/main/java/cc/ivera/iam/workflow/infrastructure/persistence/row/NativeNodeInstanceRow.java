package cc.ivera.iam.workflow.infrastructure.persistence.row;

import java.time.Instant;

public record NativeNodeInstanceRow(
        long id,
        long tenantId,
        String processInstanceId,
        String activityId,
        String activityName,
        String nodeType,
        String approvalMode,
        int quorumThreshold,
        int totalTasks,
        int approvedCount,
        int rejectedCount,
        String nextActivityOverride,
        String status,
        int loopRound,
        Instant startedAt,
        Instant completedAt,
        long version) {
}
