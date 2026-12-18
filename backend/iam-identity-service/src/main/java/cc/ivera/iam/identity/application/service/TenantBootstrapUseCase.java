package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.command.TenantBootstrapCommand;
import cc.ivera.iam.identity.application.model.TenantBootstrapResult;
import cc.ivera.iam.identity.application.port.out.IdentityProjectionCommand;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.application.port.out.MenuRepository;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.TenantPermissionProvisioningPort;
import cc.ivera.iam.identity.application.port.out.TenantProjectionCommand;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.TransactionRunner;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.domain.model.IdentityType;
import cc.ivera.iam.identity.domain.model.Role;
import cc.ivera.iam.identity.domain.model.RoleStatus;
import cc.ivera.iam.identity.domain.model.Tenant;
import cc.ivera.iam.identity.domain.model.TenantStatus;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserRole;
import cc.ivera.iam.identity.domain.model.UserStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

/**
 * Tenant bootstrap Saga orchestrator (DEF-061 / DEF-170 ③):
 * <ol>
 *   <li><b>Phase 1 (short local TX)</b>: persists tenant in {@code INITIALIZING}, initial admin user,
 *       login identity, {@code TENANT_ADMIN} role and binding, then commits to release DB locks.</li>
 *   <li><b>Phase 2 (outside DB TX)</b>: executes remote HTTP provisioning ({@code initUserPassword}
 *       in {@code iam-auth-service} and {@code provisionAdminPermissions} in {@code iam-authorization-service});
 *       on failure compensates by marking the tenant {@code SUSPENDED} (Fail-Closed).</li>
 *   <li><b>Phase 3 (short local TX)</b>: activates the tenant ({@code INITIALIZING -> ACTIVE})
 *       and appends login projection Outbox events atomically.</li>
 * </ol>
 */
public class TenantBootstrapUseCase {

    private static final Logger log = LoggerFactory.getLogger(TenantBootstrapUseCase.class);

    static final String DEFAULT_ADMIN_ROLE_CODE = "TENANT_ADMIN";
    static final String DEFAULT_ADMIN_ROLE_NAME = "租户管理员";

    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;
    private final TenantPermissionProvisioningPort permissionProvisioningPort;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final LoginProjectionOutboxPort loginProjectionOutboxPort;
    private final TransactionRunner transactionRunner;

    public TenantBootstrapUseCase(
            TenantRepository tenantRepository,
            UserRepository userRepository,
            RoleRepository roleRepository,
            UserRoleRepository userRoleRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            LoginProjectionOutboxPort loginProjectionOutboxPort) {
        this(tenantRepository, userRepository, roleRepository, userRoleRepository,
                null, null, idGenerator, clock, loginProjectionOutboxPort, TransactionRunner.DIRECT);
    }

    public TenantBootstrapUseCase(
            TenantRepository tenantRepository,
            UserRepository userRepository,
            RoleRepository roleRepository,
            UserRoleRepository userRoleRepository,
            MenuRepository menuRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            LoginProjectionOutboxPort loginProjectionOutboxPort) {
        this(tenantRepository, userRepository, roleRepository, userRoleRepository,
                menuRepository, null, idGenerator, clock, loginProjectionOutboxPort, TransactionRunner.DIRECT);
    }

    public TenantBootstrapUseCase(
            TenantRepository tenantRepository,
            UserRepository userRepository,
            RoleRepository roleRepository,
            UserRoleRepository userRoleRepository,
            MenuRepository menuRepository,
            TenantPermissionProvisioningPort permissionProvisioningPort,
            PositiveIdGenerator idGenerator,
            Clock clock,
            LoginProjectionOutboxPort loginProjectionOutboxPort) {
        this(tenantRepository, userRepository, roleRepository, userRoleRepository,
                menuRepository, permissionProvisioningPort, idGenerator, clock,
                loginProjectionOutboxPort, TransactionRunner.DIRECT);
    }

    public TenantBootstrapUseCase(
            TenantRepository tenantRepository,
            UserRepository userRepository,
            RoleRepository roleRepository,
            UserRoleRepository userRoleRepository,
            MenuRepository menuRepository,
            TenantPermissionProvisioningPort permissionProvisioningPort,
            PositiveIdGenerator idGenerator,
            Clock clock,
            LoginProjectionOutboxPort loginProjectionOutboxPort,
            TransactionRunner transactionRunner) {
        this.tenantRepository = Objects.requireNonNull(tenantRepository);
        this.userRepository = Objects.requireNonNull(userRepository);
        this.roleRepository = Objects.requireNonNull(roleRepository);
        this.userRoleRepository = Objects.requireNonNull(userRoleRepository);
        this.permissionProvisioningPort = permissionProvisioningPort;
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.loginProjectionOutboxPort = Objects.requireNonNull(loginProjectionOutboxPort);
        this.transactionRunner = transactionRunner == null ? TransactionRunner.DIRECT : transactionRunner;
    }

    public TenantBootstrapResult bootstrap(TenantBootstrapCommand command) {
        Objects.requireNonNull(command, "command must not be null");

        // Phase 1: Short local transaction — create tenant (INITIALIZING) and local identity graph.
        BootstrapSeed seed = transactionRunner.execute(() -> {
            if (tenantRepository.findByCode(command.tenantCode()).isPresent()) {
                throw new IllegalStateException("tenant already bootstrapped: " + command.tenantCode());
            }

            Instant now = clock.instant();
            long tenantId = idGenerator.nextId();
            long userId = idGenerator.nextId();

            Tenant tenant = new Tenant(
                    tenantId, command.tenantCode(), command.tenantName(),
                    TenantStatus.INITIALIZING, 0, now, now);
            tenantRepository.save(tenant);

            User admin = new User(
                    userId, tenantId,
                    command.identityType() == IdentityType.USERNAME ? command.identity() : null,
                    command.displayName(),
                    command.identityType() == IdentityType.EMAIL ? command.identity() : null,
                    command.identityType() == IdentityType.PHONE ? command.identity() : null,
                    UserStatus.ACTIVE, 0, now, now);
            userRepository.save(admin);

            long identityId = idGenerator.nextId();
            userRepository.saveUserIdentity(
                    identityId,
                    tenantId,
                    userId,
                    command.identityType().name(),
                    command.identity(),
                    userId,
                    "ACTIVE");

            long adminRoleId = idGenerator.nextId();
            Role adminRole = new Role(
                    adminRoleId,
                    tenantId,
                    DEFAULT_ADMIN_ROLE_CODE,
                    DEFAULT_ADMIN_ROLE_NAME,
                    "Bootstrap tenant administrator role",
                    100,
                    RoleStatus.ACTIVE,
                    0L,
                    now,
                    now);
            roleRepository.save(adminRole);

            UserRole binding = new UserRole(
                    idGenerator.nextId(),
                    tenantId,
                    userId,
                    adminRoleId,
                    UserRole.Status.ACTIVE,
                    now,
                    null,
                    0L);
            userRoleRepository.save(binding);

            return new BootstrapSeed(tenantId, userId, identityId, adminRoleId);
        });

        // Phase 2: Remote provisioning OUTSIDE any database transaction, with Fail-Closed compensation.
        try {
            userRepository.initUserPassword(seed.tenantId(), seed.userId(), command.initialPassword());
            if (permissionProvisioningPort != null) {
                permissionProvisioningPort.provisionAdminPermissions(seed.tenantId(), seed.adminRoleId());
            }
        } catch (RuntimeException ex) {
            compensateFailedBootstrap(seed.tenantId(), ex);
            throw ex;
        }

        // Phase 3: Short local transaction — activate tenant and append login projection Outbox events.
        transactionRunner.executeWithoutResult(() -> {
            tenantRepository.updateStatus(seed.tenantId(), TenantStatus.ACTIVE, 0L);

            Instant occurredAt = clock.instant();
            loginProjectionOutboxPort.appendTenantChanged(new TenantProjectionCommand(
                    seed.tenantId(), command.tenantCode(), TenantStatus.ACTIVE.name()), occurredAt);
            loginProjectionOutboxPort.appendIdentityChanged(new IdentityProjectionCommand(
                    seed.identityId(),
                    seed.tenantId(),
                    seed.userId(),
                    command.tenantCode(),
                    command.identityType().name(),
                    command.identity(),
                    UserStatus.ACTIVE.name(),
                    TenantStatus.ACTIVE.name(),
                    "ACTIVE",
                    false), occurredAt);
        });

        return new TenantBootstrapResult(seed.tenantId(), TenantStatus.ACTIVE, idGenerator.nextId());
    }

    private void compensateFailedBootstrap(long tenantId, RuntimeException cause) {
        try {
            transactionRunner.executeWithoutResult(
                    () -> tenantRepository.updateStatus(tenantId, TenantStatus.SUSPENDED, 0L));
            log.warn("Compensated failed tenant bootstrap by marking tenant {} SUSPENDED: {}",
                    tenantId, cause.getMessage());
        } catch (RuntimeException compensationEx) {
            log.error("Failed to compensate tenant bootstrap for tenant {}", tenantId, compensationEx);
            cause.addSuppressed(compensationEx);
        }
    }

    private record BootstrapSeed(long tenantId, long userId, long identityId, long adminRoleId) {
    }
}
