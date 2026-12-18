package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;

public record PermissionApprovalRow(
        long id,
        long tenantId,
        long applicantUserId,
        String requestType,
        long targetId,
        String targetName,
        String justification,
        int durationHours,
        String status,
        String processInstanceId,
        String workflowKey,
        Integer workflowVersion,
        Long approverUserId,
        String decisionComment,
        Instant decidedAt,
        long version,
        Instant createdAt) {
}
