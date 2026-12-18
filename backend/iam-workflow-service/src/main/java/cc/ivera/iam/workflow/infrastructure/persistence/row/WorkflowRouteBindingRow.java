package cc.ivera.iam.workflow.infrastructure.persistence.row;

import java.time.Instant;

public record WorkflowRouteBindingRow(
        long id,
        long tenantId,
        String routeName,
        String requestType,
        int priority,
        String matchConditionJson,
        String modelKey,
        String processDefinitionKey,
        String status,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
