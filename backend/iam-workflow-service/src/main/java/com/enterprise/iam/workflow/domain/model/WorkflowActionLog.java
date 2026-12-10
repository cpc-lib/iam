package com.enterprise.iam.workflow.domain.model;

import java.time.Instant;
import java.util.Objects;

public record WorkflowActionLog(
        long id,
        long tenantId,
        String processInstanceId,
        String businessKey,
        String taskId,
        String activityId,
        String activityName,
        String actionType,
        long operatorUserId,
        Long targetUserId,
        String comment,
        String detailJson,
        Instant createdAt) {

    public WorkflowActionLog {
        if (id <= 0 || tenantId <= 0 || operatorUserId <= 0) {
            throw new IllegalArgumentException("id, tenantId, and operatorUserId must be positive");
        }
        Objects.requireNonNull(processInstanceId, "processInstanceId must not be null");
        Objects.requireNonNull(businessKey, "businessKey must not be null");
        Objects.requireNonNull(actionType, "actionType must not be null");
    }
}
