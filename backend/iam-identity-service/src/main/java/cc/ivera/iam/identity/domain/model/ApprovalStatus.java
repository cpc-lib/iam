package cc.ivera.iam.identity.domain.model;

public enum ApprovalStatus {
    /** 本地已受理、工作流尚未受理（Outbox 事件已落库，等待异步投递）。 */
    SUBMITTING,
    PENDING,
    IN_PROGRESS,
    RETURNED_FOR_REVISION,
    APPROVED,
    REJECTED,
    CANCELLED,
    GRANT_BLOCKED_SOD
}
