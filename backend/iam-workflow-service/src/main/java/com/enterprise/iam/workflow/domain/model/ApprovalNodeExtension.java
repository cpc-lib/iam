package com.enterprise.iam.workflow.domain.model;

public record ApprovalNodeExtension(
        String activityId,
        String activityName,
        String nodeType,
        ApprovalMode approvalMode,
        int quorumThreshold,
        AssigneeStrategy assigneeStrategy,
        String assigneeConfigJson,
        EmptyAssigneePolicy emptyAssigneePolicy,
        String fallbackConfigJson,
        boolean allowReturn,
        boolean allowTransfer,
        boolean allowAddSign,
        String ccConfigJson) {

    public static ApprovalNodeExtension defaultFor(String activityId, String activityName) {
        return new ApprovalNodeExtension(
                activityId,
                activityName,
                "APPROVAL",
                ApprovalMode.OR_SIGN,
                1,
                AssigneeStrategy.SPECIFIC_USERS,
                null,
                EmptyAssigneePolicy.BLOCK,
                null,
                true,
                true,
                true,
                null);
    }
}
