package cc.ivera.iam.workflow.infrastructure.persistence.row;

import java.time.Instant;

public record WorkflowInstanceExtRow(
        long id,
        long tenantId,
        String processInstanceId,
        String processDefinitionId,
        String workflowKey,
        int workflowVersion,
        String businessKey,
        String requestType,
        long applicantUserId,
        long targetId,
        String targetName,
        String justification,
        int durationHours,
        String status,
        Instant startedAt,
        Instant completedAt,
        long version) {
}
