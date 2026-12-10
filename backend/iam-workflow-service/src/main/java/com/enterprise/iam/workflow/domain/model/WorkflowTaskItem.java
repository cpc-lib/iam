package com.enterprise.iam.workflow.domain.model;

import java.time.Instant;

public record WorkflowTaskItem(
        String taskId,
        String processInstanceId,
        String businessKey,
        String activityId,
        String activityName,
        String assigneeUserId,
        String ownerUserId,
        String delegationState,
        String nodeType,
        String approvalMode,
        boolean allowReturn,
        boolean allowTransfer,
        boolean allowAddSign,
        String requestType,
        String applicantUserId,
        String targetId,
        String targetName,
        String justification,
        int durationHours,
        Instant createdAt,
        Instant endTime) {
}
