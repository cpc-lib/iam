package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.command.BindUserRoleCommand;
import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.domain.model.ReservedRoleCodes;
import cc.ivera.iam.identity.domain.model.RoleStatus;
import cc.ivera.iam.identity.domain.model.SodConflictCheckResult;
import cc.ivera.iam.identity.domain.model.UserRole;
import cc.ivera.iam.identity.domain.model.UserStatus;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class BindUserRoleUseCase {

    private final UserRoleRepository userRoleRepository;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final SodPolicyUseCase sodPolicyUseCase;
    private final long rootTenantId;
    private final AuditEventRecorder auditEventRecorder;

    public BindUserRoleUseCase(
            UserRoleRepository userRoleRepository,
            UserRepository userRepository,
            RoleRepository roleRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            SodPolicyUseCase sodPolicyUseCase,
            long rootTenantId,
            AuditEventRecorder auditEventRecorder) {
        this.userRoleRepository = Objects.requireNonNull(userRoleRepository);
        this.userRepository = Objects.requireNonNull(userRepository);
        this.roleRepository = Objects.requireNonNull(roleRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.sodPolicyUseCase = sodPolicyUseCase;
        this.rootTenantId = rootTenantId;
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder);
    }

    @Transactional(rollbackFor = Exception.class)
    public void bind(BindUserRoleCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        long tenantId = command.tenantId();
        var userOpt = userRepository.findById(tenantId, command.userId());
        if (userOpt.isEmpty()) {
            Long userTenantId = userRepository.findTenantIdByUserId(command.userId());
            if (userTenantId != null && userTenantId > 0) {
                tenantId = userTenantId;
                userOpt = userRepository.findById(tenantId, command.userId());
            }
        }
        var user = userOpt.orElseThrow(() -> new IllegalArgumentException("user not found"));
        if (user.status() == UserStatus.DISABLED) {
            throw new IllegalStateException("cannot bind role to disabled user");
        }
        long resolvedTenantId = user.tenantId();
        var roleOpt = roleRepository.findById(resolvedTenantId, command.roleId());
        if (roleOpt.isEmpty()) {
            Long roleTenantId = roleRepository.findTenantIdByRoleId(command.roleId());
            if (roleTenantId != null && roleTenantId > 0) {
                roleOpt = roleRepository.findById(roleTenantId, command.roleId());
            }
        }
        var role = roleOpt.orElseThrow(() -> new IllegalArgumentException("role not found"));
        if (role.status() != RoleStatus.ACTIVE) {
            throw new IllegalStateException("cannot bind disabled role");
        }
        // DEF-167: reserved platform role codes can only be bound inside the root tenant.
        if (ReservedRoleCodes.isReserved(role.roleCode()) && resolvedTenantId != rootTenantId) {
            throw new SecurityException("reserved platform role code cannot be bound outside the root tenant");
        }
        if (role.tenantId() != command.tenantId()) {
            throw new SecurityException("无权分配未由本租户管理的角色 (角色所属租户: " + role.tenantId() + ")");
        }

        if (resolvedTenantId != command.tenantId()) {
            throw new SecurityException("无权跨租户分配角色");
        }

        if (userRoleRepository.findActive(resolvedTenantId, command.userId(), command.roleId())
                .isPresent()) {
            return;
        }

        if (sodPolicyUseCase != null) {
            Set<Long> candidateRoles = new LinkedHashSet<>();
            for (UserRole activeRole : userRoleRepository.findActiveByUser(resolvedTenantId, command.userId())) {
                candidateRoles.add(activeRole.roleId());
            }
            candidateRoles.add(command.roleId());
            SodConflictCheckResult sodCheck = sodPolicyUseCase.checkRoleConflict(resolvedTenantId, candidateRoles);
            if (sodCheck.violated()) {
                throw new IllegalStateException(
                        "IAM_SOD_CONFLICT_VIOLATION: Role assignment violates SoD policy ["
                                + sodCheck.violatedPolicyCode() + " - " + sodCheck.violatedPolicyName() + "]");
            }
        }

        Instant now = clock.instant();
        Instant expireTime = command.expireTime();
        if (expireTime != null && !expireTime.isAfter(now)) {
            throw new IllegalArgumentException("expireTime must be in the future");
        }
        long id = idGenerator.nextId();
        UserRole binding = new UserRole(
                id, resolvedTenantId, command.userId(), command.roleId(),
                UserRole.Status.ACTIVE, now, expireTime, 0);
        userRoleRepository.save(binding);
        if (command.operatorId() != null) {
            Map<String, Object> auditDetails = expireTime != null
                    ? Map.of("userId", command.userId(), "roleId", command.roleId(), "expireTime", expireTime.toString())
                    : Map.of("userId", command.userId(), "roleId", command.roleId());
            auditEventRecorder.record(new AuditEvent(
                    resolvedTenantId,
                    command.operatorId(),
                    "GRANT",
                    "USER_ROLE",
                    command.roleId(),
                    auditDetails,
                    null,
                    null));
        }
    }
}
