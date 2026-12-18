package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.identity.application.port.out.PlatformMenuRepository;
import cc.ivera.iam.identity.application.port.out.TenantMenuEntitlementRepository;
import cc.ivera.iam.identity.application.port.out.TenantPackageRepository;
import cc.ivera.iam.identity.domain.model.EntitlementMode;
import cc.ivera.iam.identity.domain.model.PlatformGovernanceException;
import cc.ivera.iam.identity.domain.model.PlatformMenu;
import cc.ivera.iam.identity.domain.model.TenantMenuEntitlement;
import cc.ivera.iam.identity.domain.model.TenantPackage;
import cc.ivera.iam.identity.domain.service.EntitlementDiffCalculator;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * SPEC 48 Phase 2: batch synchronizes an updated tenant package's menu set to all active tenants
 * currently bound to that package ({@code entitlement_mode = 'PACKAGE'}), with dry-run diff preview.
 */
public class SyncTenantPackageUseCase {

    private final TenantPackageRepository packageRepository;
    private final PlatformMenuRepository platformMenuRepository;
    private final TenantMenuEntitlementRepository entitlementRepository;
    private final AssignTenantMenusUseCase assignTenantMenusUseCase;
    private final long rootTenantId;
    private final Clock clock;
    private final AuditEventRecorder auditEventRecorder;

    public SyncTenantPackageUseCase(
            TenantPackageRepository packageRepository,
            PlatformMenuRepository platformMenuRepository,
            TenantMenuEntitlementRepository entitlementRepository,
            AssignTenantMenusUseCase assignTenantMenusUseCase,
            long rootTenantId,
            Clock clock,
            AuditEventRecorder auditEventRecorder) {
        this.packageRepository = Objects.requireNonNull(packageRepository);
        this.platformMenuRepository = Objects.requireNonNull(platformMenuRepository);
        this.entitlementRepository = Objects.requireNonNull(entitlementRepository);
        this.assignTenantMenusUseCase = Objects.requireNonNull(assignTenantMenusUseCase);
        this.rootTenantId = rootTenantId;
        this.clock = Objects.requireNonNull(clock);
        this.auditEventRecorder = Objects.requireNonNull(auditEventRecorder);
    }

    public SyncPackageResult sync(SyncPackageCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        TenantPackage pkg = packageRepository.findById(command.packageId())
                .orElseThrow(() -> PlatformGovernanceException.packageNotFound(command.packageId()));
        if (!pkg.isActive()) {
            throw PlatformGovernanceException.packageDisabled(pkg.id());
        }

        List<Long> packageMenuIds = packageRepository.findMenuIdsByPackageId(pkg.id());
        List<PlatformMenu> fullCatalog = platformMenuRepository.findAll(null, null);
        List<Long> boundTenantIds = packageRepository.findBoundActiveTenantIds(pkg.id());

        int affectedTenantCount = 0;
        int syncedTenantCount = 0;
        int unchangedTenantCount = 0;
        int totalAddedCount = 0;
        int totalRemovedCount = 0;
        int totalPrunedRoleMenuCount = 0;
        int totalPrunedApiPermissionCount = 0;
        List<TenantSyncDetail> details = new ArrayList<>();

        for (Long tenantId : boundTenantIds) {
            if (tenantId == null || (rootTenantId > 0 && tenantId == rootTenantId)) {
                continue;
            }
            var metaOpt = entitlementRepository.findTenantMeta(tenantId);
            if (metaOpt.isEmpty()) {
                continue;
            }
            var meta = metaOpt.get();
            List<Long> currentIds = entitlementRepository.findByTenantId(tenantId).stream()
                    .map(TenantMenuEntitlement::platformMenuId)
                    .toList();
            var diff = EntitlementDiffCalculator.compute(fullCatalog, packageMenuIds, currentIds);
            boolean hasChanges = !diff.addedMenuIds().isEmpty() || !diff.removedMenuIds().isEmpty();

            if (!hasChanges) {
                unchangedTenantCount++;
                details.add(new TenantSyncDetail(
                        tenantId, meta.tenantCode(), 0, 0, 0, 0, "UNCHANGED"));
                continue;
            }

            affectedTenantCount++;
            totalAddedCount += diff.addedMenuIds().size();
            totalRemovedCount += diff.removedMenuIds().size();

            if (command.dryRun()) {
                details.add(new TenantSyncDetail(
                        tenantId,
                        meta.tenantCode(),
                        diff.addedMenuIds().size(),
                        diff.removedMenuIds().size(),
                        0,
                        0,
                        "PREVIEW"));
            } else {
                String effectiveReason = (command.reason() == null || command.reason().isBlank())
                        ? "Package batch sync: " + pkg.packageCode()
                        : command.reason().trim();
                var res = assignTenantMenusUseCase.assign(new AssignTenantMenusUseCase.AssignTenantMenusCommand(
                        command.actorTenantId(),
                        command.actorUserId(),
                        tenantId,
                        meta.entitlementVersion(),
                        EntitlementMode.PACKAGE,
                        pkg.id(),
                        null,
                        command.syncTenantAdminMenus(),
                        effectiveReason));
                syncedTenantCount++;
                totalPrunedRoleMenuCount += res.prunedRoleMenuCount();
                totalPrunedApiPermissionCount += res.prunedApiPermissionCount();
                details.add(new TenantSyncDetail(
                        tenantId,
                        meta.tenantCode(),
                        res.addedMenuIds().size(),
                        res.removedMenuIds().size(),
                        res.prunedRoleMenuCount(),
                        res.prunedApiPermissionCount(),
                        "SYNCED"));
            }
        }

        if (!command.dryRun()) {
            Instant now = clock.instant();
            Map<String, Object> auditDetails = new LinkedHashMap<>();
            auditDetails.put("packageCode", pkg.packageCode());
            auditDetails.put("boundTenantCount", boundTenantIds.size());
            auditDetails.put("syncedTenantCount", syncedTenantCount);
            auditDetails.put("unchangedTenantCount", unchangedTenantCount);
            auditDetails.put("totalAddedCount", totalAddedCount);
            auditDetails.put("totalRemovedCount", totalRemovedCount);
            auditDetails.put("totalPrunedRoleMenuCount", totalPrunedRoleMenuCount);
            auditDetails.put("totalPrunedApiPermissionCount", totalPrunedApiPermissionCount);
            auditDetails.put("reason", command.reason() == null ? "" : command.reason().trim());

            auditEventRecorder.record(new AuditEvent(
                    command.actorTenantId(),
                    command.actorUserId(),
                    "SYNC_PACKAGE",
                    "TENANT_PACKAGE",
                    pkg.id(),
                    auditDetails,
                    null,
                    now));
        }

        return new SyncPackageResult(
                pkg.id(),
                pkg.packageCode(),
                command.dryRun(),
                boundTenantIds.size(),
                affectedTenantCount,
                syncedTenantCount,
                unchangedTenantCount,
                totalAddedCount,
                totalRemovedCount,
                totalPrunedRoleMenuCount,
                totalPrunedApiPermissionCount,
                List.copyOf(details));
    }

    public record SyncPackageCommand(
            long actorTenantId,
            long actorUserId,
            long packageId,
            boolean dryRun,
            boolean syncTenantAdminMenus,
            String reason) {
    }

    public record TenantSyncDetail(
            long tenantId,
            String tenantCode,
            int addedCount,
            int removedCount,
            int prunedRoleMenuCount,
            int prunedApiPermissionCount,
            String status) {
    }

    public record SyncPackageResult(
            long packageId,
            String packageCode,
            boolean dryRun,
            int boundTenantCount,
            int affectedTenantCount,
            int syncedTenantCount,
            int unchangedTenantCount,
            int totalAddedCount,
            int totalRemovedCount,
            int totalPrunedRoleMenuCount,
            int totalPrunedApiPermissionCount,
            List<TenantSyncDetail> details) {
    }
}
