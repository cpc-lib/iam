package cc.ivera.iam.workflow.infrastructure.persistence.row;

import java.time.Instant;

public record WorkflowCcRecordRow(
        long id,
        long tenantId,
        String processInstanceId,
        String businessKey,
        String activityId,
        String activityName,
        long ccUserId,
        String readStatus,
        Instant readAt,
        Instant createdAt) {
}
