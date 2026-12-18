package cc.ivera.iam.workflow.infrastructure.persistence.row;

import java.time.Instant;

public record WorkflowModelRow(
        long id,
        long tenantId,
        String modelKey,
        String modelName,
        String category,
        String description,
        String bpmnXml,
        String status,
        String latestDeploymentId,
        String latestProcessDefId,
        int latestVersion,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
