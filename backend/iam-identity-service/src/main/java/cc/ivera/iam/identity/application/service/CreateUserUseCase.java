package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.command.CreateUserCommand;
import cc.ivera.iam.identity.application.command.UserAssignmentInput;
import cc.ivera.iam.identity.application.model.CreateUserResult;
import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.IdentityProjectionCommand;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.application.port.out.TenantGovernanceConfigRepository;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.domain.model.IdentityType;
import cc.ivera.iam.identity.domain.model.PlatformGovernanceException;
import cc.ivera.iam.identity.domain.model.TenantStatus;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserStatus;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class CreateUserUseCase {

    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final AuditEventRecorder auditEventRecorder;
    private final LoginProjectionOutboxPort loginProjectionOutboxPort;
    private final ManageUserAssignmentsUseCase manageUserAssignmentsUseCase;
    private final TenantGovernanceConfigRepository tenantGovernanceConfigRepository;

    public CreateUserUseCase(
            UserRepository userRepository,
            TenantRepository tenantRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            AuditEventRecorder auditEventRecorder,
            LoginProjectionOutboxPort loginProjectionOutboxPort) {
        this(userRepository, tenantRepository, idGenerator, clock, auditEventRecorder,
                loginProjectionOutboxPort, null, null);
    }

    public CreateUserUseCase(
            UserRepository userRepository,
            TenantRepository tenantRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            AuditEventRecorder auditEventRecorder,
            LoginProjectionOutboxPort loginProjectionOutboxPort,
            ManageUserAssignmentsUseCase manageUserAssignmentsUseCase) {
        this(userRepository, tenantRepository, idGenerator, clock, auditEventRecorder,
                loginProjectionOutboxPort, manageUserAssignmentsUseCase, null);
    }

    public CreateUserUseCase(
            UserRepository userRepository,
            TenantRepository tenantRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            AuditEventRecorder auditEventRecorder,
            LoginProjectionOutboxPort loginProjectionOutboxPort,
            ManageUserAssignmentsUseCase manageUserAssignmentsUseCase,
            TenantGovernanceConfigRepository tenantGovernanceConfigRepository) {
        this.userRepository = Objects.requireNonNull(userRepository);
        this.tenantRepository = Objects.requireNonNull(tenantRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder);
        this.loginProjectionOutboxPort = Objects.requireNonNull(loginProjectionOutboxPort);
        this.manageUserAssignmentsUseCase = manageUserAssignmentsUseCase;
        this.tenantGovernanceConfigRepository = tenantGovernanceConfigRepository;
    }

    @Transactional(rollbackFor = Exception.class)
    public CreateUserResult create(CreateUserCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        var tenant = tenantRepository.findById(command.tenantId())
                .orElseThrow(() -> new IllegalArgumentException("tenant not found"));
        if (tenant.status() != TenantStatus.ACTIVE) {
            throw new IllegalStateException("tenant is not active");
        }
        // DEF-172: Enforce tenant hard user quota when configured.
        if (tenantGovernanceConfigRepository != null) {
            var quotaOpt = tenantGovernanceConfigRepository.findQuota(command.tenantId());
            if (quotaOpt.isPresent()) {
                long usedUsers = tenantGovernanceConfigRepository.countActiveUsers(command.tenantId());
                if (usedUsers >= quotaOpt.get().maxUsers()) {
                    throw PlatformGovernanceException.tenantQuotaExceeded(
                            "users", usedUsers, quotaOpt.get().maxUsers());
                }
            }
        }

        List<UserAssignmentInput> resolvedAssignments = ManageUserAssignmentsUseCase.resolveMutualExclusiveInput(
                command.departmentId(), command.positionId(), command.assignments());

        Instant now = clock.instant();
        long userId = idGenerator.nextId();
        Long mirrorDepartmentId = command.departmentId();
        Long mirrorPositionId = command.positionId();
        if (resolvedAssignments != null && manageUserAssignmentsUseCase != null) {
            var mirror = manageUserAssignmentsUseCase.validateAssignmentsAndResolveMirror(
                    command.tenantId(), userId, resolvedAssignments, now);
            mirrorDepartmentId = mirror.departmentId();
            mirrorPositionId = mirror.positionId();
        } else if (resolvedAssignments != null) {
            for (UserAssignmentInput input : resolvedAssignments) {
                if (input != null && input.assignmentType() == cc.ivera.iam.identity.domain.model.AssignmentType.PRIMARY) {
                    mirrorDepartmentId = input.departmentId();
                    mirrorPositionId = input.positionId();
                    break;
                }
            }
        }

        String username = command.identityType() == IdentityType.USERNAME ? command.identityValue() : null;
        String email = command.email() != null ? command.email()
                : (command.identityType() == IdentityType.EMAIL ? command.identityValue() : null);
        String phone = command.phone() != null ? command.phone()
                : (command.identityType() == IdentityType.PHONE ? command.identityValue() : null);

        boolean hasInitialPassword = command.initialPassword() != null && !command.initialPassword().isBlank();
        UserStatus initialStatus = hasInitialPassword ? UserStatus.ACTIVE : UserStatus.INVITED;

        User user = new User(
                userId,
                command.tenantId(),
                username,
                command.displayName(),
                email,
                phone,
                mirrorDepartmentId,
                mirrorPositionId,
                initialStatus,
                0,
                now,
                now);
        userRepository.save(user);

        if (resolvedAssignments != null && !resolvedAssignments.isEmpty() && manageUserAssignmentsUseCase != null) {
            manageUserAssignmentsUseCase.applyValidatedAssignments(
                    command.tenantId(), userId, resolvedAssignments, now);
        }

        // 1. Save primary login identity
        List<IdentityProjectionCommand> projectionChanges = new ArrayList<>(3);
        long identityId = idGenerator.nextId();
        userRepository.saveUserIdentity(
                identityId,
                command.tenantId(),
                userId,
                command.identityType().name(),
                command.identityValue(),
                userId,
                "ACTIVE");
        projectionChanges.add(new IdentityProjectionCommand(
                identityId,
                command.tenantId(),
                userId,
                tenant.tenantCode(),
                command.identityType().name(),
                command.identityValue(),
                initialStatus.name(),
                tenant.status().name(),
                "ACTIVE",
                false));

        // 2. Save auxiliary identities (email/phone) if provided and distinct
        if (email != null && !email.isBlank() && command.identityType() != IdentityType.EMAIL) {
            long emailIdentityId = idGenerator.nextId();
            userRepository.saveUserIdentity(
                    emailIdentityId,
                    command.tenantId(),
                    userId,
                    IdentityType.EMAIL.name(),
                    email,
                    userId,
                    "ACTIVE");
            projectionChanges.add(new IdentityProjectionCommand(
                    emailIdentityId,
                    command.tenantId(),
                    userId,
                    tenant.tenantCode(),
                    IdentityType.EMAIL.name(),
                    email,
                    initialStatus.name(),
                    tenant.status().name(),
                    "ACTIVE",
                    false));
        }
        if (phone != null && !phone.isBlank() && command.identityType() != IdentityType.PHONE) {
            long phoneIdentityId = idGenerator.nextId();
            userRepository.saveUserIdentity(
                    phoneIdentityId,
                    command.tenantId(),
                    userId,
                    IdentityType.PHONE.name(),
                    phone,
                    userId,
                    "ACTIVE");
            projectionChanges.add(new IdentityProjectionCommand(
                    phoneIdentityId,
                    command.tenantId(),
                    userId,
                    tenant.tenantCode(),
                    IdentityType.PHONE.name(),
                    phone,
                    initialStatus.name(),
                    tenant.status().name(),
                    "ACTIVE",
                    false));
        }

        // 3. Initialize password credential and user security state
        if (hasInitialPassword) {
            userRepository.initUserPassword(command.tenantId(), userId, command.initialPassword());
        }

        if (command.operatorId() != null) {
            auditEventRecorder.record(new AuditEvent(
                    command.tenantId(),
                    command.operatorId(),
                    "CREATE",
                    "USER",
                    userId,
                    null,
                    null,
                    null));
        }
        for (IdentityProjectionCommand projectionChange : projectionChanges) {
            loginProjectionOutboxPort.appendIdentityChanged(projectionChange, now);
        }

        return new CreateUserResult(userId, initialStatus, 0);
    }
}
