package cc.ivera.iam.identity.application.port.out;

import cc.ivera.iam.identity.domain.model.ApprovalStatus;
import cc.ivera.iam.identity.domain.model.PermissionApprovalRequest;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface PermissionApprovalRepository {

    PermissionApprovalRequest save(PermissionApprovalRequest request);

    Optional<PermissionApprovalRequest> findById(long tenantId, long id);

    List<PermissionApprovalRequest> findByTenant(long tenantId, String status);

    boolean updateDecision(
            long tenantId,
            long id,
            ApprovalStatus status,
            long approverUserId,
            String comment,
            Instant decidedAt);

    boolean updateWorkflowDecision(
            long tenantId,
            long id,
            ApprovalStatus status,
            Long approverUserId,
            String comment,
            Instant decidedAt);

    boolean updateRevisionSubmission(
            long tenantId,
            long id,
            String justification,
            int durationHours);

    /**
     * 回填工作流实例信息并把 {@code SUBMITTING} 推进到 {@code IN_PROGRESS}。
     *
     * @return 是否发生迁移（重复投递返回 {@code false}，视为幂等成功）
     */
    boolean updateWorkflowStarted(
            long tenantId,
            long id,
            String processInstanceId,
            String workflowKey,
            Integer workflowVersion);
}
