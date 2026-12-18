package cc.ivera.iam.identity.infrastructure.persistence;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.TenantMenuEntitlementRepository;
import cc.ivera.iam.identity.domain.model.EntitlementMode;
import cc.ivera.iam.identity.domain.model.PlatformMenu;
import cc.ivera.iam.identity.domain.model.TenantMenuEntitlement;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.PlatformGovernanceMapper;
import cc.ivera.iam.identity.infrastructure.persistence.row.TenantEntitlementMetaRow;
import cc.ivera.iam.identity.infrastructure.persistence.row.TenantMenuEntitlementRow;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * JDBC / MyBatis XML adapter for SPEC 48 tenant menu entitlements.
 * Runs Phase 1 (dsK tenant shard writes) inside its own local {@link TransactionTemplate},
 * keeping ds0 global {@code iam_tenant} version updates strictly outside that transaction.
 */
public final class JdbcTenantMenuEntitlementRepository implements TenantMenuEntitlementRepository {

    private final PlatformGovernanceMapper mapper;
    private final PositiveIdGenerator idGenerator;
    private final TransactionTemplate transactionTemplate;

    public JdbcTenantMenuEntitlementRepository(
            PlatformGovernanceMapper mapper,
            PositiveIdGenerator idGenerator,
            PlatformTransactionManager transactionManager) {
        this.mapper = Objects.requireNonNull(mapper);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.transactionTemplate = transactionManager == null ? null : new TransactionTemplate(transactionManager);
    }

    @Override
    public List<TenantMenuEntitlement> findByTenantId(long tenantId) {
        List<TenantMenuEntitlementRow> rows = mapper.selectTenantEntitlements(tenantId);
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        return rows.stream()
                .map(r -> new TenantMenuEntitlement(
                        r.id(), r.tenantId(), r.platformMenuId(), r.menuKey(),
                        r.sourceType(), r.grantedBy(), r.grantedAt(), r.version()))
                .toList();
    }

    @Override
    public Optional<TenantEntitlementMeta> findTenantMeta(long tenantId) {
        TenantEntitlementMetaRow row = mapper.selectTenantEntitlementMeta(tenantId);
        if (row == null) {
            return Optional.empty();
        }
        EntitlementMode mode = row.entitlementMode() == null || row.entitlementMode().isBlank()
                ? EntitlementMode.PACKAGE
                : EntitlementMode.valueOf(row.entitlementMode());
        return Optional.of(new TenantEntitlementMeta(
                row.tenantId(),
                row.tenantCode(),
                row.tenantName(),
                row.status(),
                row.packageId(),
                mode,
                row.entitlementVersion()));
    }

    @Override
    public SyncResult applyTenantEntitlements(
            long tenantId,
            List<TenantMenuEntitlement> entitlements,
            List<PlatformMenu> effectiveMenus,
            boolean syncTenantAdminMenus) {
        if (transactionTemplate == null) {
            return doApplyTenantEntitlements(tenantId, entitlements, effectiveMenus, syncTenantAdminMenus);
        }
        SyncResult result = transactionTemplate.execute(
                status -> doApplyTenantEntitlements(tenantId, entitlements, effectiveMenus, syncTenantAdminMenus));
        return result == null ? new SyncResult(0, 0, false) : result;
    }

    private SyncResult doApplyTenantEntitlements(
            long tenantId,
            List<TenantMenuEntitlement> entitlements,
            List<PlatformMenu> effectiveMenus,
            boolean syncTenantAdminMenus) {
        Instant now = Instant.now();

        // 1. Replace tenant entitlement boundary rows.
        mapper.deleteTenantEntitlements(tenantId);
        for (TenantMenuEntitlement item : entitlements) {
            mapper.insertTenantEntitlement(
                    item.id(),
                    item.tenantId(),
                    item.platformMenuId(),
                    item.menuKey(),
                    item.sourceType(),
                    item.grantedBy(),
                    item.grantedAt(),
                    item.version());
        }

        // 2. Project platform menus into tenant iam_menu (roots first so parentId resolves cleanly).
        List<String> entitledKeys = effectiveMenus.stream().map(PlatformMenu::menuKey).toList();
        if (entitledKeys.isEmpty()) {
            mapper.disableAllPlatformSyncedMenus(tenantId, now);
            int pruned = mapper.deleteAllRoleMenusByTenant(tenantId);
            return new SyncResult(0, pruned, syncTenantAdminMenus);
        }

        mapper.disableUnentitledPlatformSyncedMenus(tenantId, entitledKeys, now);

        Map<Long, Long> platformToTenantMenuId = new LinkedHashMap<>();
        List<PlatformMenu> orderedMenus = orderParentsFirst(effectiveMenus);
        List<Long> projectedTenantMenuIds = new ArrayList<>(orderedMenus.size());

        for (PlatformMenu pm : orderedMenus) {
            Long existingId = mapper.selectTenantMenuIdByKey(tenantId, pm.menuKey());
            long tenantMenuId = existingId != null ? existingId : idGenerator.nextId();
            Long tenantParentId = pm.parentId() == null ? null : platformToTenantMenuId.get(pm.parentId());
            mapper.upsertProjectedTenantMenu(
                    tenantMenuId,
                    tenantId,
                    pm.id(),
                    tenantParentId,
                    pm.menuKey(),
                    pm.title(),
                    pm.path(),
                    pm.component(),
                    pm.icon(),
                    pm.sortOrder(),
                    pm.permissionCode(),
                    pm.visible(),
                    now);
            platformToTenantMenuId.put(pm.id(), tenantMenuId);
            projectedTenantMenuIds.add(tenantMenuId);
        }

        // 3. Cascade-prune revoked menus from ALL roles in the target tenant.
        int pruned = mapper.pruneRevokedRoleMenusByTenant(tenantId, projectedTenantMenuIds);

        // 4. Optionally synchronize TENANT_ADMIN role menus.
        boolean adminSynced = false;
        if (syncTenantAdminMenus) {
            Long adminRoleId = mapper.selectTenantAdminRoleId(tenantId);
            if (adminRoleId != null && adminRoleId > 0) {
                mapper.deleteRoleMenusByRole(tenantId, adminRoleId);
                for (Long menuId : projectedTenantMenuIds) {
                    mapper.insertRoleMenu(idGenerator.nextId(), tenantId, adminRoleId, menuId, now);
                }
                adminSynced = true;
            }
        }

        return new SyncResult(projectedTenantMenuIds.size(), pruned, adminSynced);
    }

    @Override
    public boolean updateTenantEntitlementMeta(
            long tenantId,
            Long packageId,
            EntitlementMode entitlementMode,
            long expectedEntitlementVersion) {
        return mapper.updateTenantEntitlementMeta(
                tenantId,
                packageId,
                entitlementMode.name(),
                expectedEntitlementVersion,
                Instant.now()) == 1;
    }

    @Override
    public List<Long> findTenantAdminAssignedPlatformMenuIds(long tenantId) {
        List<Long> ids = mapper.selectTenantAdminAssignedPlatformMenuIds(tenantId);
        return ids == null ? List.of() : ids;
    }

    @Override
    public Set<Long> findEntitledTenantMenuIds(long tenantId) {
        List<Long> ids = mapper.selectEntitledTenantMenuIds(tenantId);
        return ids == null ? Set.of() : new LinkedHashSet<>(ids);
    }

    private static List<PlatformMenu> orderParentsFirst(List<PlatformMenu> menus) {
        List<PlatformMenu> remaining = new ArrayList<>(menus);
        List<PlatformMenu> ordered = new ArrayList<>(menus.size());
        Set<Long> placed = new LinkedHashSet<>();
        int maxPasses = remaining.size() + 1;
        for (int pass = 0; pass < maxPasses && !remaining.isEmpty(); pass++) {
            boolean progressed = false;
            var it = remaining.iterator();
            while (it.hasNext()) {
                PlatformMenu m = it.next();
                if (m.parentId() == null || placed.contains(m.parentId())) {
                    ordered.add(m);
                    placed.add(m.id());
                    it.remove();
                    progressed = true;
                }
            }
            if (!progressed) {
                ordered.addAll(remaining);
                break;
            }
        }
        return ordered;
    }
}
