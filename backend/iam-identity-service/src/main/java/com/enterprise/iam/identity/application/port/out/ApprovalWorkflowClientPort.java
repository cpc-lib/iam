package com.enterprise.iam.identity.application.port.out;

import com.enterprise.iam.identity.domain.model.ApprovalRequestType;

public interface ApprovalWorkflowClientPort {

    WorkflowStartResult startWorkflow(WorkflowStartCommand command);

    void resubmitWorkflow(long tenantId, long requestId, long applicantUserId, String justification, int durationHours);

    void cancelWorkflow(long tenantId, long requestId, long applicantUserId, String reason);

    record WorkflowStartCommand(
            long tenantId,
            long requestId,
            long applicantUserId,
            Long applicantDepartmentId,
            Long applicantPositionId,
            ApprovalRequestType requestType,
            long targetId,
            String targetName,
            String justification,
            int durationHours) {
    }

    record WorkflowStartResult(
            String processInstanceId,
            String workflowKey,
            int workflowVersion) {
    }
}
