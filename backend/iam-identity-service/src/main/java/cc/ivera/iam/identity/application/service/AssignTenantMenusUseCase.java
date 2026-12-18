package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.PlatformMenuRepository;
import cc.ivera.iam.identity.application.port.out.TenantMenuEntitlementRepository;
import cc.ivera.iam.identity.application.port.out.TenantPackageRepository;
import cc.ivera.iam.identity.application.port.out.TenantPermissionProvisioningPort;
import cc.ivera.iam.identity.domain.model.EntitlementMode;
import cc.ivera.iam.identity.domain.model.MenuScope;
import cc.ivera.iam.identity.domain.model.PlatformGovernanceException;
import cc.ivera.iam.identity.domain.model.PlatformMenu;
import cc.ivera.iam.identity.domain.model.TenantMenuEntitlement;
import cc.ivera.iam.identity.domain.model.TenantPackage;
import cc.ivera.iam.identity.domain.service.EntitlementDiffCalculator;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Platform super admin use case for viewing and assigning target tenant menu entitlements
 * and synchronizing TENANT_ADMIN menus with cascading revocation (SPEC 48 §16.4 & §16.5).
 *
 * <p>Deliberately avoids wrapping ds0 (global iam_tenant) and dsK (sharded entitlement/menu/role_menu)
 * writes inside a single {@code @Transactional} boundary so single-shard transaction rules (§10.9)
 * remain strictly satisfied.</p>
 */
public class AssignTenantMenusUseCase {

    private static final Pattern PERMISSION_CODE_TOKEN = Pattern.compile("[a-zA-Z0-9_-]+:[a-zA-Z0-9_-]+");

    private final TenantMenuEntitlementRepository entitlementRepository;
    private final PlatformMenuRepository platformMenuRepository;
    private final TenantPackageRepository packageRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;
    private final long rootTenantId;
    private final AuditEventRecorder auditEventRecorder;
    private final TenantPermissionProvisioningPort permissionProvisioningPort;

    public AssignTenantMenusUseCase(
            TenantMenuEntitlementRepository entitlementRepository,
            PlatformMenuRepository platformMenuRepository,
            TenantPackageRepository packageRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            long rootTenantId,
            AuditEventRecorder auditEventRecorder) {
        this(entitlementRepository, platformMenuRepository, packageRepository,
                idGenerator, clock, rootTenantId, auditEventRecorder, null);
    }

    public AssignTenantMenusUseCase(
            TenantMenuEntitlementRepository entitlementRepository,
            PlatformMenuRepository platformMenuRepository,
            TenantPackageRepository packageRepository,
            PositiveIdGenerator idGenerator,
            Clock clock,
            long rootTenantId,
            AuditEventRecorder auditEventRecorder,
            TenantPermissionProvisioningPort permissionProvisioningPort) {
        this.entitlementRepository = Objects.requireNonNull(entitlementRepository);
        this.platformMenuRepository = Objects.requireNonNull(platformMenuRepository);
        this.packageRepository = Objects.requireNonNull(packageRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
        this.rootTenantId = rootTenantId;
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder);
        this.permissionProvisioningPort = permissionProvisioningPort;
    }

    public TenantMenuView getTenantMenuView(long targetTenantId) {
        var meta = entitlementRepository.findTenantMeta(targetTenantId)
                .orElseThrow(() -> PlatformGovernanceException.tenantNotFound(targetTenantId));
        List<PlatformMenu> assignableCatalog = platformMenuRepository.findAll(null, "ACTIVE").stream()
                .filter(menu -> menu.menuScope().isAssignableToTenant())
                .toList();
        List<Long> entitledIds = entitlementRepository.findByTenantId(targetTenantId).stream()
                .map(TenantMenuEntitlement::platformMenuId)
                .toList();
        List<Long> tenantAdminIds = entitlementRepository.findTenantAdminAssignedPlatformMenuIds(targetTenantId);
        return new TenantMenuView(
                meta.tenantId(),
                meta.tenantCode(),
                meta.tenantName(),
                meta.packageId(),
                meta.entitlementMode(),
                meta.entitlementVersion(),
                assignableCatalog,
                entitledIds,
                tenantAdminIds);
    }

    public AssignResult assign(AssignTenantMenusCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        if (command.targetTenantId() <= 0 || command.actorUserId() <= 0) {
            throw new IllegalArgumentException("targetTenantId and actorUserId must be positive");
        }
        if (rootTenantId > 0 && command.targetTenantId() == rootTenantId) {
            throw PlatformGovernanceException.rootTenantProtected(
                    "Platform root tenant cannot be restricted by tenant menu entitlements");
        }

        var meta = entitlementRepository.findTenantMeta(command.targetTenantId())
                .orElseThrow(() -> PlatformGovernanceException.tenantNotFound(command.targetTenantId()));
        if (command.entitlementVersion() != meta.entitlementVersion()) {
            throw PlatformGovernanceException.entitlementVersionConflict(
                    command.entitlementVersion(), meta.entitlementVersion());
        }

        EntitlementMode mode = command.entitlementMode() == null ? EntitlementMode.CUSTOM : command.entitlementMode();
        Long resolvedPackageId = null;
        List<Long> requestedMenuIds;
        String sourceType;

        if (mode == EntitlementMode.PACKAGE) {
            if (command.packageId() == null || command.packageId() <= 0) {
                throw new IllegalArgumentException("packageId is required when entitlementMode is PACKAGE");
            }
            TenantPackage pkg = packageRepository.findById(command.packageId())
                    .orElseThrow(() -> PlatformGovernanceException.packageNotFound(command.packageId()));
            if (!pkg.isActive()) {
                throw PlatformGovernanceException.packageDisabled(pkg.id());
            }
            resolvedPackageId = pkg.id();
            requestedMenuIds = packageRepository.findMenuIdsByPackageId(pkg.id());
            sourceType = "PACKAGE";
        } else {
            requestedMenuIds = command.platformMenuIds() == null ? List.of() : command.platformMenuIds();
            sourceType = "DIRECT_GRANT";
        }

        List<PlatformMenu> fullCatalog = platformMenuRepository.findAll(null, null);
        List<Long> currentEntitledIds = entitlementRepository.findByTenantId(command.targetTenantId()).stream()
                .map(TenantMenuEntitlement::platformMenuId)
                .toList();

        EntitlementDiffCalculator.EntitlementDiff diff =
                EntitlementDiffCalculator.compute(fullCatalog, requestedMenuIds, currentEntitledIds);

        if (!diff.removedMenuIds().isEmpty() && (command.reason() == null || command.reason().isBlank())) {
            throw new IllegalArgumentException("reason is required when revoking menus from a tenant");
        }

        Instant now = clock.instant();
        long nextVersion = meta.entitlementVersion() + 1;
        List<TenantMenuEntitlement> entitlements = new ArrayList<>(diff.effectiveMenus().size());
        for (PlatformMenu menu : diff.effectiveMenus()) {
            entitlements.add(new TenantMenuEntitlement(
                    idGenerator.nextId(),
                    command.targetTenantId(),
                    menu.id(),
                    menu.menuKey(),
                    sourceType,
                    command.actorUserId(),
                    now,
                    nextVersion));
        }

        // Phase 1: Single-shard dsK atomic write (entitlements + iam_menu sync + role_menu prune/sync).
        TenantMenuEntitlementRepository.SyncResult sync = entitlementRepository.applyTenantEntitlements(
                command.targetTenantId(),
                entitlements,
                diff.effectiveMenus(),
                command.syncTenantAdminMenus());

        // Phase 2: Global ds0 metadata version bump with optimistic lock.
        boolean metaUpdated = entitlementRepository.updateTenantEntitlementMeta(
                command.targetTenantId(),
                resolvedPackageId,
                mode,
                meta.entitlementVersion());
        if (!metaUpdated) {
            throw PlatformGovernanceException.entitlementVersionConflict(
                    meta.entitlementVersion(), meta.entitlementVersion() + 1);
        }

        // Phase 3 (SPEC 48 Phase 2): Cross-service backend API permission boundary pruning in iam-authorization-service.
        int prunedApiPermissionCount = 0;
        if (!diff.removedMenuIds().isEmpty() && permissionProvisioningPort != null) {
            List<String> revokedPermissionCodes = collectRevokedPermissionCodes(
                    fullCatalog, diff.removedMenuIds(), diff.effectiveMenus());
            if (!revokedPermissionCodes.isEmpty()) {
                prunedApiPermissionCount = permissionProvisioningPort.pruneRevokedPermissions(
                        command.targetTenantId(), revokedPermissionCodes, command.reason());
            }
        }

        Map<String, Object> details = new LinkedHashMap<>();
        details.put("targetTenantId", command.targetTenantId());
        details.put("entitlementMode", mode.name());
        if (resolvedPackageId != null) {
            details.put("packageId", resolvedPackageId);
        }
        details.put("entitlementVersion", nextVersion);
        details.put("effectiveMenuCount", diff.effectiveMenuIds().size());
        details.put("addedCount", diff.addedMenuIds().size());
        details.put("removedCount", diff.removedMenuIds().size());
        details.put("prunedRoleMenuCount", sync.prunedRoleMenuCount());
        details.put("prunedApiPermissionCount", prunedApiPermissionCount);
        details.put("reason", command.reason() == null ? "" : command.reason().trim());

        auditEventRecorder.record(new AuditEvent(
                command.actorTenantId(),
                command.actorUserId(),
                "ASSIGN_MENUS",
                "TENANT_ENTITLEMENT",
                command.targetTenantId(),
                details,
                null,
                now));

        return new AssignResult(
                command.targetTenantId(),
                mode,
                resolvedPackageId,
                nextVersion,
                diff.effectiveMenuIds().size(),
                diff.addedMenuIds(),
                diff.removedMenuIds(),
                sync.prunedRoleMenuCount(),
                prunedApiPermissionCount,
                sync.tenantAdminSynced());
    }

    static List<String> collectRevokedPermissionCodes(
            List<PlatformMenu> fullCatalog,
            List<Long> removedMenuIds,
            List<PlatformMenu> effectiveMenus) {
        if (removedMenuIds == null || removedMenuIds.isEmpty()) {
            return List.of();
        }
        Map<Long, PlatformMenu> byId = new LinkedHashMap<>();
        for (PlatformMenu m : fullCatalog) {
            byId.put(m.id(), m);
        }
        Set<String> stillEntitledCodes = new LinkedHashSet<>();
        for (PlatformMenu effective : effectiveMenus) {
            extractPermissionCodes(effective, stillEntitledCodes);
        }
        Set<String> revokedCodes = new LinkedHashSet<>();
        for (Long removedId : removedMenuIds) {
            PlatformMenu removed = byId.get(removedId);
            if (removed != null) {
                extractPermissionCodes(removed, revokedCodes);
            }
        }
        revokedCodes.removeAll(stillEntitledCodes);
        return List.copyOf(revokedCodes);
    }

    private static void extractPermissionCodes(PlatformMenu menu, Set<String> sink) {
        if (menu.permissionCode() != null && menu.permissionCode().contains(":")) {
            sink.add(menu.permissionCode().trim());
        }
        if (menu.permissionCodesJson() != null && !menu.permissionCodesJson().isBlank()) {
            Matcher matcher = PERMISSION_CODE_TOKEN.matcher(menu.permissionCodesJson());
            while (matcher.find()) {
                sink.add(matcher.group());
            }
        }
    }

    public record AssignTenantMenusCommand(
            long actorTenantId,
            long actorUserId,
            long targetTenantId,
            long entitlementVersion,
            EntitlementMode entitlementMode,
            Long packageId,
            List<Long> platformMenuIds,
            boolean syncTenantAdminMenus,
            String reason) {
    }

    public record TenantMenuView(
            long tenantId,
            String tenantCode,
            String tenantName,
            Long packageId,
            EntitlementMode entitlementMode,
            long entitlementVersion,
            List<PlatformMenu> assignableCatalog,
            List<Long> entitledPlatformMenuIds,
            List<Long> tenantAdminPlatformMenuIds) {
    }

    public record AssignResult(
            long tenantId,
            EntitlementMode entitlementMode,
            Long packageId,
            long entitlementVersion,
            int effectiveMenuCount,
            List<Long> addedMenuIds,
            List<Long> removedMenuIds,
            int prunedRoleMenuCount,
            int prunedApiPermissionCount,
            boolean tenantAdminSynced) {
    }
}
