package cc.ivera.iam.identity.application.port.out;

import cc.ivera.iam.identity.domain.model.ApprovalRequestType;

import java.time.Instant;

/**
 * 审批命令的 Outbox 出站端口：在调用方已开启的审批写事务内追加待投递事件，
 * 绝不自开事务（SPEC §5.4）。
 */
public interface ApprovalWorkflowOutboxPort {

    String AGGREGATE_TYPE = "PERMISSION_APPROVAL";

    void appendSubmit(SubmitCommand command, Instant occurredAt);

    void appendCancel(CancelCommand command, Instant occurredAt);

    void appendResubmit(ResubmitCommand command, Instant occurredAt);

    record SubmitCommand(
            long tenantId,
            long requestId,
            long applicantUserId,
            Long applicantDepartmentId,
            Long applicantPositionId,
            ApprovalRequestType requestType,
            long targetId,
            String targetName,
            String justification,
            int durationHours,
            long aggregateVersion) {
    }

    record CancelCommand(
            long tenantId,
            long requestId,
            long applicantUserId,
            String reason,
            long aggregateVersion) {
    }

    record ResubmitCommand(
            long tenantId,
            long requestId,
            long applicantUserId,
            String justification,
            int durationHours,
            long aggregateVersion) {
    }
}
