package cc.ivera.iam.identity.domain.service;

import cc.ivera.iam.identity.domain.model.PlatformGovernanceException;
import cc.ivera.iam.identity.domain.model.PlatformMenu;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure domain service computing validated tenant menu entitlement sets and diffs (SPEC 48 §16.5 / §16.7).
 */
public final class EntitlementDiffCalculator {

    private EntitlementDiffCalculator() {
    }

    /**
     * Validates that every requested menu exists, is active, and is not {@code PLATFORM_ONLY},
     * automatically expands ancestor directory nodes, and computes added/removed diffs.
     */
    public static EntitlementDiff compute(
            List<PlatformMenu> catalog,
            Collection<Long> requestedMenuIds,
            Collection<Long> currentEntitledMenuIds) {
        Map<Long, PlatformMenu> catalogById = new LinkedHashMap<>();
        for (PlatformMenu menu : catalog) {
            catalogById.put(menu.id(), menu);
        }

        Set<Long> effectiveIds = new LinkedHashSet<>();
        if (requestedMenuIds != null) {
            for (Long requestedId : requestedMenuIds) {
                if (requestedId == null || requestedId <= 0) {
                    throw new IllegalArgumentException("platformMenuIds must contain positive integers");
                }
                PlatformMenu menu = catalogById.get(requestedId);
                if (menu == null || !menu.isActive()) {
                    throw new IllegalArgumentException("platform menu not found or inactive: " + requestedId);
                }
                if (!menu.menuScope().isAssignableToTenant()) {
                    throw PlatformGovernanceException.platformOnlyMenuForbidden(menu.menuKey());
                }
                effectiveIds.add(menu.id());

                // Auto-include ancestor directories (ensuring no PLATFORM_ONLY ancestor slips in).
                Long parentId = menu.parentId();
                Set<Long> visited = new LinkedHashSet<>();
                visited.add(menu.id());
                while (parentId != null && visited.add(parentId)) {
                    PlatformMenu parent = catalogById.get(parentId);
                    if (parent == null) {
                        break;
                    }
                    if (!parent.menuScope().isAssignableToTenant()) {
                        throw PlatformGovernanceException.platformOnlyMenuForbidden(parent.menuKey());
                    }
                    effectiveIds.add(parent.id());
                    parentId = parent.parentId();
                }
            }
        }

        Set<Long> previousIds = currentEntitledMenuIds == null
                ? Set.of()
                : new LinkedHashSet<>(currentEntitledMenuIds);

        List<Long> added = new ArrayList<>();
        for (Long id : effectiveIds) {
            if (!previousIds.contains(id)) {
                added.add(id);
            }
        }
        List<Long> removed = new ArrayList<>();
        for (Long id : previousIds) {
            if (!effectiveIds.contains(id)) {
                removed.add(id);
            }
        }

        List<PlatformMenu> effectiveMenus = new ArrayList<>();
        for (Long id : effectiveIds) {
            PlatformMenu menu = catalogById.get(id);
            if (menu != null) {
                effectiveMenus.add(menu);
            }
        }

        return new EntitlementDiff(
                List.copyOf(effectiveIds),
                List.copyOf(effectiveMenus),
                List.copyOf(added),
                List.copyOf(removed));
    }

    public record EntitlementDiff(
            List<Long> effectiveMenuIds,
            List<PlatformMenu> effectiveMenus,
            List<Long> addedMenuIds,
            List<Long> removedMenuIds) {
    }
}
