package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.identity.application.command.DisableUserCommand;
import cc.ivera.iam.identity.application.model.CreateUserResult;
import cc.ivera.iam.identity.application.port.out.IdentityProjectionCommand;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.application.port.out.TenantPermissionProvisioningPort;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserDepartmentRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.application.port.out.UserSessionRevocationPort;
import cc.ivera.iam.identity.domain.model.UserStatus;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public class DisableUserUseCase {

    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final UserSessionRevocationPort sessionRevocationPort;
    private final AuditEventRecorder auditEventRecorder;
    private final LoginProjectionOutboxPort loginProjectionOutboxPort;
    private final Clock clock;
    private final UserRoleRepository userRoleRepository;
    private final UserDepartmentRepository userDepartmentRepository;
    private final TenantPermissionProvisioningPort permissionProvisioningPort;
    private final ManageGlobalMembershipUseCase globalMembershipUseCase;

    public DisableUserUseCase(
            UserRepository userRepository,
            TenantRepository tenantRepository,
            UserSessionRevocationPort sessionRevocationPort,
            AuditEventRecorder auditEventRecorder,
            LoginProjectionOutboxPort loginProjectionOutboxPort,
            Clock clock) {
        this(userRepository, tenantRepository, sessionRevocationPort, auditEventRecorder,
                loginProjectionOutboxPort, clock, null, null, null, null);
    }

    public DisableUserUseCase(
            UserRepository userRepository,
            TenantRepository tenantRepository,
            UserSessionRevocationPort sessionRevocationPort,
            AuditEventRecorder auditEventRecorder,
            LoginProjectionOutboxPort loginProjectionOutboxPort,
            Clock clock,
            UserRoleRepository userRoleRepository,
            UserDepartmentRepository userDepartmentRepository,
            TenantPermissionProvisioningPort permissionProvisioningPort) {
        this(userRepository, tenantRepository, sessionRevocationPort, auditEventRecorder,
                loginProjectionOutboxPort, clock, userRoleRepository, userDepartmentRepository,
                permissionProvisioningPort, null);
    }

    public DisableUserUseCase(
            UserRepository userRepository,
            TenantRepository tenantRepository,
            UserSessionRevocationPort sessionRevocationPort,
            AuditEventRecorder auditEventRecorder,
            LoginProjectionOutboxPort loginProjectionOutboxPort,
            Clock clock,
            UserRoleRepository userRoleRepository,
            UserDepartmentRepository userDepartmentRepository,
            TenantPermissionProvisioningPort permissionProvisioningPort,
            ManageGlobalMembershipUseCase globalMembershipUseCase) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.tenantRepository = Objects.requireNonNull(tenantRepository);
        this.sessionRevocationPort = sessionRevocationPort;
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder);
        this.loginProjectionOutboxPort = Objects.requireNonNull(loginProjectionOutboxPort);
        this.clock = Objects.requireNonNull(clock);
        this.userRoleRepository = userRoleRepository;
        this.userDepartmentRepository = userDepartmentRepository;
        this.permissionProvisioningPort = permissionProvisioningPort;
        this.globalMembershipUseCase = globalMembershipUseCase;
    }

    @Transactional(rollbackFor = Exception.class)
    public CreateUserResult disable(DisableUserCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        var existingUser = userRepository.findById(command.tenantId(), command.userId())
                .orElseThrow(() -> new IllegalArgumentException("用户不存在 (ID: " + command.userId() + ")"));
        // DEF-167: protection derives from the platform administrator role binding in the
        // root tenant, not from a hard-coded username that any tenant could create.
        if (userRepository.isPlatformAdmin(command.tenantId(), command.userId())) {
            throw new IllegalArgumentException("超级系统管理员账号受系统核心安全保护，不可进行禁用操作");
        }
        if (existingUser.status() == UserStatus.DISABLED) {
            return new CreateUserResult(existingUser.id(), existingUser.status(), existingUser.version());
        }
        Instant occurredAt = clock.instant();
        long version = (command.version() > 0) ? command.version() : existingUser.version();
        userRepository.updateStatus(
                command.tenantId(), command.userId(), UserStatus.DISABLED, version);

        // DEF-173 ③: JML Offboarding cleanup — revoke active role bindings & department assignments
        // atomically within the same tenant shard to prevent privilege creep / dangling positions.
        int revokedRoleCount = 0;
        if (userRoleRepository != null) {
            revokedRoleCount = userRoleRepository.revokeAllActiveByUser(
                    command.tenantId(), command.userId(), occurredAt);
        }
        int revokedAssignmentCount = 0;
        if (userDepartmentRepository != null) {
            revokedAssignmentCount = userDepartmentRepository.revokeAllActiveByUser(
                    command.tenantId(), command.userId(), occurredAt);
        }

        if (sessionRevocationPort != null) {
            sessionRevocationPort.kickUserSessions(command.tenantId(), command.userId());
        }
        if (revokedRoleCount > 0 && permissionProvisioningPort != null) {
            permissionProvisioningPort.bumpTenantPermissionVersion(
                    command.tenantId(), "USER_DISABLED_JML_CLEANUP:" + command.userId());
        }
        // DEF-194: Automatically initiate 4-domain JML offboarding handover checklist upon user disable.
        if (globalMembershipUseCase != null) {
            globalMembershipUseCase.initiateOffboardingHandover(
                    command.tenantId(),
                    command.userId(),
                    null,
                    "AUTO_ON_USER_DISABLE: " + (command.reason() == null ? "" : command.reason()),
                    command.operatorId());
        }
        if (command.operatorId() != null) {
            Map<String, Object> auditDetails = new LinkedHashMap<>();
            auditDetails.put("reason", command.reason());
            if (userRoleRepository != null) {
                auditDetails.put("revokedRoleCount", revokedRoleCount);
            }
            if (userDepartmentRepository != null) {
                auditDetails.put("revokedAssignmentCount", revokedAssignmentCount);
            }
            auditEventRecorder.record(new AuditEvent(
                    command.tenantId(),
                    command.operatorId(),
                    "DISABLE",
                    "USER",
                    command.userId(),
                    auditDetails,
                    null,
                    null));
        }
        var tenant = tenantRepository.findById(command.tenantId())
                .orElseThrow(() -> new IllegalStateException("tenant not found for disabled user"));
        for (var identity : userRepository.findIdentitiesByUser(command.tenantId(), command.userId())) {
            loginProjectionOutboxPort.appendIdentityChanged(new IdentityProjectionCommand(
                    identity.id(),
                    identity.tenantId(),
                    identity.userId(),
                    tenant.tenantCode(),
                    identity.identityType(),
                    identity.identityKey(),
                    UserStatus.DISABLED.name(),
                    tenant.status().name(),
                    identity.status(),
                    false), occurredAt);
        }
        var user = userRepository.findById(command.tenantId(), command.userId())
                .orElseThrow(() -> new IllegalStateException("user not found after disable"));
        return new CreateUserResult(user.id(), user.status(), user.version());
    }
}
