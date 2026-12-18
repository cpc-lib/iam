package cc.ivera.iam.workflow.infrastructure.persistence.row;

import java.time.Instant;

public record WorkflowCallbackOutboxRow(
        long id,
        long tenantId,
        String idempotencyKey,
        String processInstanceId,
        String businessKey,
        String finalStatus,
        Long finalApproverUserId,
        String finalComment,
        String deliveryStatus,
        int retryCount,
        Instant nextRetryAt,
        String lastError,
        Instant createdAt,
        Instant updatedAt) {
}
