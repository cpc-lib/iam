package com.enterprise.iam.workflow.domain.model;

import java.time.Instant;
import java.util.Objects;

public record WorkflowCcRecord(
        long id,
        long tenantId,
        String processInstanceId,
        String businessKey,
        String activityId,
        String activityName,
        long ccUserId,
        String readStatus,
        Instant readAt,
        Instant createdAt) {

    public WorkflowCcRecord {
        if (id <= 0 || tenantId <= 0 || ccUserId <= 0) {
            throw new IllegalArgumentException("id, tenantId, and ccUserId must be positive");
        }
        Objects.requireNonNull(processInstanceId, "processInstanceId must not be null");
        Objects.requireNonNull(businessKey, "businessKey must not be null");
        Objects.requireNonNull(activityId, "activityId must not be null");
    }
}
