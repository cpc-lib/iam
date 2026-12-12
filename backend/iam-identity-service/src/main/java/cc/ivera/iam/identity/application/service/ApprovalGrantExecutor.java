package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.ResourceShareExecutionPort;
import cc.ivera.iam.identity.application.port.out.TeamRoleAssignmentPort;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.domain.model.ApprovalRequestType;
import cc.ivera.iam.identity.domain.model.PermissionApprovalRequest;
import cc.ivera.iam.identity.domain.model.UserRole;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * 审批通过后的授权落地：角色绑定、团队角色与资源分享按请求类型分别执行。
 */
public final class ApprovalGrantExecutor {

    private final UserRoleRepository userRoleRepository;
    private final PositiveIdGenerator idGenerator;
    private final TeamRoleAssignmentPort teamRoleAssignmentPort;
    private final ResourceShareExecutionPort resourceShareExecutionPort;

    public ApprovalGrantExecutor(
            UserRoleRepository userRoleRepository,
            PositiveIdGenerator idGenerator,
            TeamRoleAssignmentPort teamRoleAssignmentPort,
            ResourceShareExecutionPort resourceShareExecutionPort) {
        this.userRoleRepository = Objects.requireNonNull(
                userRoleRepository, "userRoleRepository must not be null");
        this.idGenerator = Objects.requireNonNull(idGenerator, "idGenerator must not be null");
        this.teamRoleAssignmentPort = teamRoleAssignmentPort;
        this.resourceShareExecutionPort = resourceShareExecutionPort;
    }

    public void execute(long tenantId, PermissionApprovalRequest request, Instant now) {
        if (request.requestType() == ApprovalRequestType.ROLE_ASSIGN) {
            if (userRoleRepository.findActive(tenantId, request.applicantUserId(), request.targetId()).isEmpty()) {
                Instant expireTime = now.plus(Duration.ofHours(request.durationHours()));
                UserRole binding = new UserRole(
                        idGenerator.nextId(),
                        tenantId,
                        request.applicantUserId(),
                        request.targetId(),
                        UserRole.Status.ACTIVE,
                        now,
                        expireTime,
                        0L);
                userRoleRepository.save(binding);
            }
        } else if (request.requestType() == ApprovalRequestType.TEAM_ROLE_ASSIGN) {
            if (teamRoleAssignmentPort != null) {
                teamRoleAssignmentPort.assignTeamRole(
                        tenantId, request.applicantUserId(), request.targetId(), request.durationHours());
            }
        } else if (request.requestType() == ApprovalRequestType.RESOURCE_SHARE) {
            if (resourceShareExecutionPort != null) {
                resourceShareExecutionPort.grantResourceShare(
                        tenantId, request.applicantUserId(), request.targetId(), request.durationHours());
            }
        }
    }
}
