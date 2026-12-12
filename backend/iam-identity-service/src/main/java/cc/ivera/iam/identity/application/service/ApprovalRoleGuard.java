package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.domain.model.Role;
import cc.ivera.iam.identity.domain.model.RoleStatus;
import cc.ivera.iam.identity.domain.model.SodConflictCheckResult;
import cc.ivera.iam.identity.domain.model.UserRole;

import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * 审批目标角色校验与职责分离（SoD）冲突检查。
 */
public final class ApprovalRoleGuard {

    private final UserRoleRepository userRoleRepository;
    private final RoleRepository roleRepository;
    private final SodPolicyUseCase sodPolicyUseCase;

    public ApprovalRoleGuard(
            UserRoleRepository userRoleRepository,
            RoleRepository roleRepository,
            SodPolicyUseCase sodPolicyUseCase) {
        this.userRoleRepository = Objects.requireNonNull(
                userRoleRepository, "userRoleRepository must not be null");
        this.roleRepository = roleRepository;
        this.sodPolicyUseCase = sodPolicyUseCase;
    }

    public boolean sodPolicyEnabled() {
        return sodPolicyUseCase != null;
    }

    public void validateTargetRole(long tenantId, long roleId) {
        if (roleRepository == null) {
            return;
        }
        Role role = roleRepository.findById(tenantId, roleId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "IAM_ROLE_NOT_FOUND: target role does not belong to tenant"));
        if (role.status() != RoleStatus.ACTIVE) {
            throw new IllegalStateException("IAM_ROLE_DISABLED: target role is not ACTIVE");
        }
    }

    public void enforceRoleSodPolicy(long tenantId, long userId, long targetRoleId) {
        SodConflictCheckResult check = checkRoleSod(tenantId, userId, targetRoleId);
        if (check.violated()) {
            throw new IllegalStateException(
                    "IAM_SOD_CONFLICT_VIOLATION: Role assignment violates SoD policy ["
                            + check.violatedPolicyCode() + " - " + check.violatedPolicyName() + "]");
        }
    }

    public SodConflictCheckResult checkRoleSod(long tenantId, long userId, long targetRoleId) {
        Set<Long> candidateRoles = new LinkedHashSet<>();
        for (UserRole active : userRoleRepository.findActiveByUser(tenantId, userId)) {
            candidateRoles.add(active.roleId());
        }
        candidateRoles.add(targetRoleId);
        return sodPolicyUseCase.checkRoleConflict(tenantId, candidateRoles);
    }
}
