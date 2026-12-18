package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.identity.application.command.CreateRoleCommand;
import cc.ivera.iam.identity.application.model.CreateRoleResult;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.TenantGovernanceConfigRepository;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.domain.model.PlatformGovernanceException;
import cc.ivera.iam.identity.domain.model.ReservedRoleCodes;
import cc.ivera.iam.identity.domain.model.Role;
import cc.ivera.iam.identity.domain.model.RoleStatus;
import cc.ivera.iam.identity.domain.model.TenantStatus;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;

public class CreateRoleUseCase {

    private final RoleRepository roleRepository;
    private final TenantRepository tenantRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final long rootTenantId;
    private final AuditEventRecorder auditEventRecorder;
    private final TenantGovernanceConfigRepository tenantGovernanceConfigRepository;

    public CreateRoleUseCase(
            RoleRepository roleRepository,
            TenantRepository tenantRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            long rootTenantId,
            AuditEventRecorder auditEventRecorder) {
        this(roleRepository, tenantRepository, idGenerator, clock, rootTenantId, auditEventRecorder, null);
    }

    public CreateRoleUseCase(
            RoleRepository roleRepository,
            TenantRepository tenantRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            long rootTenantId,
            AuditEventRecorder auditEventRecorder,
            TenantGovernanceConfigRepository tenantGovernanceConfigRepository) {
        this.roleRepository = Objects.requireNonNull(roleRepository);
        this.tenantRepository = Objects.requireNonNull(tenantRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.rootTenantId = rootTenantId;
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder);
        this.tenantGovernanceConfigRepository = tenantGovernanceConfigRepository;
    }

    @Transactional(rollbackFor = Exception.class)
    public CreateRoleResult create(CreateRoleCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        // DEF-167: reserved platform role codes can only be minted inside the root tenant.
        if (ReservedRoleCodes.isReserved(command.roleCode()) && command.tenantId() != rootTenantId) {
            throw new SecurityException("reserved platform role code cannot be created outside the root tenant");
        }
        var tenant = tenantRepository.findById(command.tenantId())
                .orElseThrow(() -> new IllegalArgumentException("tenant not found"));
        if (tenant.status() != TenantStatus.ACTIVE) {
            throw new IllegalStateException("tenant is not active");
        }
        if (roleRepository.findByCode(command.tenantId(), command.roleCode()).isPresent()) {
            throw new IllegalStateException("role code already exists");
        }
        // DEF-172: Enforce tenant hard role quota when configured.
        if (tenantGovernanceConfigRepository != null) {
            var quotaOpt = tenantGovernanceConfigRepository.findQuota(command.tenantId());
            if (quotaOpt.isPresent()) {
                long usedRoles = tenantGovernanceConfigRepository.countActiveRoles(command.tenantId());
                if (usedRoles >= quotaOpt.get().maxRoles()) {
                    throw PlatformGovernanceException.tenantQuotaExceeded(
                            "roles", usedRoles, quotaOpt.get().maxRoles());
                }
            }
        }

        Instant now = clock.instant();
        long roleId = idGenerator.nextId();
        Role role = new Role(
                roleId,
                command.tenantId(),
                command.roleCode(),
                command.roleName(),
                command.description(),
                0,
                RoleStatus.ACTIVE,
                0,
                now,
                now);
        roleRepository.save(role);
        if (command.operatorId() != null) {
            auditEventRecorder.record(new AuditEvent(
                    command.tenantId(),
                    command.operatorId(),
                    "CREATE",
                    "ROLE",
                    roleId,
                    Map.of("roleCode", command.roleCode()),
                    null,
                    null));
        }
        return new CreateRoleResult(roleId, RoleStatus.ACTIVE, 0);
    }
}
