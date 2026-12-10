package com.enterprise.iam.workflow.domain.model;

import java.time.Instant;
import java.util.Objects;

public record WorkflowModel(
        long id,
        long tenantId,
        String modelKey,
        String modelName,
        String category,
        String description,
        String bpmnXml,
        WorkflowModelStatus status,
        String latestDeploymentId,
        String latestProcessDefId,
        int latestVersion,
        long version,
        Instant createdAt,
        Instant updatedAt) {

    public WorkflowModel {
        if (id <= 0 || tenantId <= 0) {
            throw new IllegalArgumentException("id and tenantId must be positive");
        }
        Objects.requireNonNull(modelKey, "modelKey must not be null");
        Objects.requireNonNull(modelName, "modelName must not be null");
        Objects.requireNonNull(bpmnXml, "bpmnXml must not be null");
        Objects.requireNonNull(status, "status must not be null");
    }
}
