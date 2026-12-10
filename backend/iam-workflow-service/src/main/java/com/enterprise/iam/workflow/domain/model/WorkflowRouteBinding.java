package com.enterprise.iam.workflow.domain.model;

import java.time.Instant;
import java.util.Objects;

public record WorkflowRouteBinding(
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

    public WorkflowRouteBinding {
        if (id <= 0 || tenantId <= 0) {
            throw new IllegalArgumentException("id and tenantId must be positive");
        }
        Objects.requireNonNull(routeName, "routeName must not be null");
        Objects.requireNonNull(requestType, "requestType must not be null");
        Objects.requireNonNull(modelKey, "modelKey must not be null");
        Objects.requireNonNull(processDefinitionKey, "processDefinitionKey must not be null");
        Objects.requireNonNull(status, "status must not be null");
    }
}
