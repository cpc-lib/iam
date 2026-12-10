package com.enterprise.iam.organization.application.service;

import com.enterprise.iam.organization.application.port.out.OrganizationRepository;
import com.enterprise.iam.organization.domain.model.Organization;
import com.enterprise.iam.organization.domain.model.OrganizationLeaderChainItem;
import com.enterprise.iam.organization.domain.model.OrganizationStatus;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

public final class GetOrganizationLeaderChainUseCase {

    private final OrganizationRepository organizationRepository;

    public GetOrganizationLeaderChainUseCase(OrganizationRepository organizationRepository) {
        this.organizationRepository = Objects.requireNonNull(organizationRepository, "organizationRepository must not be null");
    }

    /**
     * Resolves the department hierarchy from the given department upward to the root,
     * returning level 1 (current department) through at most maxLevel ancestor departments.
     */
    public List<OrganizationLeaderChainItem> getLeaderChain(long tenantId, long departmentId, int maxLevel) {
        if (tenantId <= 0 || departmentId <= 0) {
            throw new IllegalArgumentException("tenantId and departmentId must be positive");
        }
        int effectiveMaxLevel = maxLevel <= 0 ? 10 : Math.min(maxLevel, 32);
        Organization current = organizationRepository.findById(tenantId, departmentId)
                .orElse(null);
        if (current == null || current.status() != OrganizationStatus.ACTIVE) {
            return List.of();
        }

        List<Long> ancestorIds = parseMaterializedPath(current.materializedPath());
        if (ancestorIds.isEmpty()) {
            ancestorIds = List.of(current.id());
        }

        List<Organization> orgs = organizationRepository.findByIds(tenantId, ancestorIds);
        List<Organization> activeChain = orgs.stream()
                .filter(org -> org.status() == OrganizationStatus.ACTIVE)
                .sorted(Comparator.comparingInt(Organization::depth).reversed())
                .limit(effectiveMaxLevel)
                .toList();

        List<OrganizationLeaderChainItem> result = new ArrayList<>(activeChain.size());
        int level = 1;
        for (Organization org : activeChain) {
            result.add(new OrganizationLeaderChainItem(
                    level++,
                    org.id(),
                    org.orgCode(),
                    org.orgName(),
                    org.leaderUserId()));
        }
        return result;
    }

    public List<Long> getActiveTeamMemberUserIds(long tenantId, long teamId) {
        if (tenantId <= 0 || teamId <= 0) {
            throw new IllegalArgumentException("tenantId and teamId must be positive");
        }
        return organizationRepository.findActiveTeamMemberUserIds(tenantId, teamId);
    }

    private static List<Long> parseMaterializedPath(String path) {
        if (path == null || path.isBlank()) {
            return List.of();
        }
        String[] parts = path.split("/");
        List<Long> ids = new ArrayList<>();
        for (String part : parts) {
            if (!part.isBlank()) {
                try {
                    long parsed = Long.parseLong(part.trim());
                    if (parsed > 0) {
                        ids.add(parsed);
                    }
                } catch (NumberFormatException ignored) {
                    // Skip non-numeric segments defensively
                }
            }
        }
        return ids;
    }
}
