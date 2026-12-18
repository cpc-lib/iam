package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.Objects;

public class UnbindUserRoleUseCase {

    private final UserRoleRepository userRoleRepository;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final AuditEventRecorder auditEventRecorder;

    public UnbindUserRoleUseCase(
            UserRoleRepository userRoleRepository,
            UserRepository userRepository,
            RoleRepository roleRepository,
            AuditEventRecorder auditEventRecorder) {
        this.userRoleRepository = Objects.requireNonNull(userRoleRepository);
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder);
    }

    public void unbind(long callerTenantId, long userId, long roleId) {
        unbind(callerTenantId, null, userId, roleId);
    }

    @Transactional(rollbackFor = Exception.class)
    public void unbind(long callerTenantId, Long callerUserId, long userId, long roleId) {
        boolean isPlatformAdmin = callerUserId != null && callerUserId > 0
                && userRepository != null
                && userRepository.isPlatformAdmin(callerTenantId, callerUserId);
        if (roleRepository != null) {
            Long roleTenant = roleRepository.findTenantIdByRoleId(roleId);
            if (roleTenant != null && roleTenant > 0 && roleTenant != callerTenantId) {
                throw new SecurityException("无权移除未由本租户管理的角色成员 (角色所属租户: " + roleTenant + ")");
            }
        }
        long resolvedTenantId = callerTenantId;
        if (userRepository != null) {
            Long uTenant = userRepository.findTenantIdByUserId(userId);
            if (uTenant != null && uTenant > 0) {
                resolvedTenantId = uTenant;
            }
        }
        if (isPlatformAdmin && resolvedTenantId != callerTenantId) {
            boolean isTenantAdmin = userRepository.isTenantAdministrator(resolvedTenantId, userId);
            if (!isTenantAdmin) {
                throw new SecurityException("超级系统管理员只能管理租户管理员，不能移除租户下其他普通用户的角色");
            }
        }
        userRoleRepository.revoke(resolvedTenantId, userId, roleId);
        if (callerUserId != null && callerUserId > 0) {
            auditEventRecorder.record(new AuditEvent(
                    resolvedTenantId,
                    callerUserId,
                    "REVOKE",
                    "USER_ROLE",
                    roleId,
                    Map.of("userId", userId, "roleId", roleId),
                    null,
                    null));
        }
    }
}
