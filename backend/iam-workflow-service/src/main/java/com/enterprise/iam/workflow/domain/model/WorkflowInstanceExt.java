package com.enterprise.iam.workflow.domain.model;

import java.time.Instant;
import java.util.Objects;

public record WorkflowInstanceExt(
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
        WorkflowInstanceStatus status,
        Instant startedAt,
        Instant completedAt,
        long version) {

    public WorkflowInstanceExt {
        if (id <= 0 || tenantId <= 0) {
            throw new IllegalArgumentException("id and tenantId must be positive");
        }
        Objects.requireNonNull(processInstanceId, "processInstanceId must not be null");
        Objects.requireNonNull(processDefinitionId, "processDefinitionId must not be null");
        Objects.requireNonNull(workflowKey, "workflowKey must not be null");
        Objects.requireNonNull(businessKey, "businessKey must not be null");
        Objects.requireNonNull(requestType, "requestType must not be null");
        Objects.requireNonNull(status, "status must not be null");
    }
}
