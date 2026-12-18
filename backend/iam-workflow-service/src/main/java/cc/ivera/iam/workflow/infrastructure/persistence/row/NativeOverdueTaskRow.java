package cc.ivera.iam.workflow.infrastructure.persistence.row;

import java.time.Instant;

public record NativeOverdueTaskRow(
        long tenantId,
        String taskId,
        String processInstanceId,
        String businessKey,
        String activityId,
        String activityName,
        String assigneeUserId,
        Instant dueAt,
        String timeoutAction) {
}
