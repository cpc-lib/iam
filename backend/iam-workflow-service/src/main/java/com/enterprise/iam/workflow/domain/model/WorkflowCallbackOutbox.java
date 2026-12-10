package com.enterprise.iam.workflow.domain.model;

import java.time.Instant;
import java.util.Objects;

public record WorkflowCallbackOutbox(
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

    public WorkflowCallbackOutbox {
        if (id <= 0 || tenantId <= 0) {
            throw new IllegalArgumentException("id and tenantId must be positive");
        }
        Objects.requireNonNull(idempotencyKey, "idempotencyKey must not be null");
        Objects.requireNonNull(processInstanceId, "processInstanceId must not be null");
        Objects.requireNonNull(businessKey, "businessKey must not be null");
        Objects.requireNonNull(finalStatus, "finalStatus must not be null");
    }
}
