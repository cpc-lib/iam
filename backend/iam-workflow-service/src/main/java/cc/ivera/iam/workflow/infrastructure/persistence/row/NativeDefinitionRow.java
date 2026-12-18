package cc.ivera.iam.workflow.infrastructure.persistence.row;

import java.time.Instant;

public record NativeDefinitionRow(
        long id,
        long tenantId,
        String processDefId,
        String processDefKey,
        String modelName,
        int defVersion,
        String deploymentId,
        String bpmnXml,
        Instant createdAt) {
}
