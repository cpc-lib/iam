package cc.ivera.iam.workflow.infrastructure.persistence.row;

import java.time.Instant;

public record WorkflowActionLogRow(
        long id,
        long tenantId,
        String processInstanceId,
        String businessKey,
        String taskId,
        String activityId,
        String activityName,
        String actionType,
        long operatorUserId,
        Long targetUserId,
        String comment,
        String detailJson,
        Instant createdAt) {
}
