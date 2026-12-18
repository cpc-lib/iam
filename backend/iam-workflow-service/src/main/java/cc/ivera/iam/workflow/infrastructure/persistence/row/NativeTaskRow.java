package cc.ivera.iam.workflow.infrastructure.persistence.row;

import java.time.Instant;

public record NativeTaskRow(
        long id,
        long tenantId,
        String taskId,
        String processInstanceId,
        long nodeInstanceId,
        String activityId,
        String activityName,
        String assigneeUserId,
        String ownerUserId,
        String delegationState,
        String taskKind,
        String status,
        String comment,
        Instant createdAt,
        Instant completedAt,
        long version) {
}
