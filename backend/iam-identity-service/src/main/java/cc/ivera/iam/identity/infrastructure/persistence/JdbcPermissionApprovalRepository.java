package cc.ivera.iam.identity.infrastructure.persistence;

import cc.ivera.iam.identity.application.port.out.PermissionApprovalRepository;
import cc.ivera.iam.identity.domain.model.ApprovalRequestType;
import cc.ivera.iam.identity.domain.model.ApprovalStatus;
import cc.ivera.iam.identity.domain.model.PermissionApprovalRequest;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.IdentityPersistenceMapper;

import cc.ivera.iam.identity.infrastructure.persistence.row.PermissionApprovalRow;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class JdbcPermissionApprovalRepository implements PermissionApprovalRepository {

    private final IdentityPersistenceMapper mapper;

    public JdbcPermissionApprovalRepository(IdentityPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
    }

    @Override
    public PermissionApprovalRequest save(PermissionApprovalRequest request) {
        int rows = mapper.insertPermissionApprovalRequest(
                request.id(),
                request.tenantId(),
                request.applicantUserId(),
                request.requestType().name(),
                request.targetId(),
                request.targetName(),
                request.justification(),
                request.durationHours(),
                request.status().name(),
                request.processInstanceId(),
                request.workflowKey(),
                request.workflowVersion(),
                request.version(),
                request.createdAt());
        if (rows != 1) {
            throw new IllegalStateException("Failed to insert permission approval request");
        }
        return request;
    }

    @Override
    public Optional<PermissionApprovalRequest> findById(long tenantId, long id) {
        return Optional.ofNullable(mapper.selectPermissionApprovalById(tenantId, id))
                .map(JdbcPermissionApprovalRepository::toDomain);
    }

    @Override
    public List<PermissionApprovalRequest> findByTenant(long tenantId, String status) {
        return mapper.selectPermissionApprovalsByTenant(tenantId, status).stream()
                .map(JdbcPermissionApprovalRepository::toDomain)
                .toList();
    }

    @Override
    public boolean updateDecision(
            long tenantId,
            long id,
            ApprovalStatus status,
            long approverUserId,
            String comment,
            Instant decidedAt) {
        return mapper.updatePermissionApprovalDecision(
                tenantId,
                id,
                status.name(),
                approverUserId,
                comment,
                decidedAt) == 1;
    }

    @Override
    public boolean updateWorkflowDecision(
            long tenantId,
            long id,
            ApprovalStatus status,
            Long approverUserId,
            String comment,
            Instant decidedAt) {
        return mapper.updatePermissionApprovalWorkflowStatus(
                tenantId,
                id,
                status.name(),
                approverUserId,
                comment,
                decidedAt) == 1;
    }

    @Override
    public boolean updateRevisionSubmission(
            long tenantId,
            long id,
            String justification,
            int durationHours) {
        return mapper.updatePermissionApprovalRevision(
                tenantId,
                id,
                justification,
                durationHours) == 1;
    }

    @Override
    public boolean updateWorkflowStarted(
            long tenantId,
            long id,
            String processInstanceId,
            String workflowKey,
            Integer workflowVersion) {
        return mapper.updatePermissionApprovalWorkflowStarted(
                tenantId, id, processInstanceId, workflowKey, workflowVersion) == 1;
    }

    private static PermissionApprovalRequest toDomain(PermissionApprovalRow row) {
        return new PermissionApprovalRequest(
                row.id(),
                row.tenantId(),
                row.applicantUserId(),
                ApprovalRequestType.valueOf(row.requestType()),
                row.targetId(),
                row.targetName(),
                row.justification(),
                row.durationHours(),
                ApprovalStatus.valueOf(row.status()),
                row.processInstanceId(),
                row.workflowKey(),
                row.workflowVersion(),
                row.approverUserId(),
                row.decisionComment(),
                row.decidedAt(),
                row.version(),
                row.createdAt());
    }
}
