package cc.ivera.iam.organization.application.service;

import cc.ivera.iam.organization.application.port.out.OrganizationRepository;
import cc.ivera.iam.organization.domain.model.Organization;
import cc.ivera.iam.organization.domain.model.OrganizationStatus;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

public class UpdateOrganizationUseCase {

    private final OrganizationRepository organizationRepository;

    public UpdateOrganizationUseCase(OrganizationRepository organizationRepository) {
        this.organizationRepository = Objects.requireNonNull(organizationRepository);
    }

    public Organization update(
            long tenantId,
            long organizationId,
            String orgCode,
            String orgName,
            Long parentId,
            long expectedVersion) {
        return update(tenantId, organizationId, orgCode, orgName, parentId, null, expectedVersion);
    }

    @Transactional(rollbackFor = Exception.class)
    public Organization update(
            long tenantId,
            long organizationId,
            String orgCode,
            String orgName,
            Long parentId,
            Long leaderUserId,
            long expectedVersion) {
        if (leaderUserId != null && leaderUserId <= 0) {
            throw new IllegalArgumentException("leaderUserId must be positive when present");
        }
        Organization existing = organizationRepository.findById(tenantId, organizationId)
                .orElseThrow(() -> new IllegalArgumentException("organization not found"));

        if (existing.version() != expectedVersion) {
            throw new IllegalStateException("IAM_OPTIMISTIC_LOCK_ERROR: organization version mismatch");
        }

        if (parentId != null && parentId == organizationId) {
            throw new IllegalArgumentException("organization cannot be its own parent");
        }

        // Check code uniqueness if changed
        if (!existing.orgCode().equals(orgCode)) {
            organizationRepository.findByCode(tenantId, orgCode).ifPresent(other -> {
                if (other.id() != organizationId) {
                    throw new IllegalStateException("organization code already exists");
                }
            });
        }

        int depth;
        String materializedPath;
        if (parentId == null) {
            depth = 0;
            materializedPath = "/" + organizationId + "/";
        } else {
            Organization parent = organizationRepository.findById(tenantId, parentId)
                    .orElseThrow(() -> new IllegalArgumentException("parent organization not found"));
            if (parent.status() != OrganizationStatus.ACTIVE) {
                throw new IllegalStateException("parent organization is not active");
            }
            if (parent.materializedPath().contains("/" + organizationId + "/")) {
                throw new IllegalStateException("circular reference detected in organization hierarchy");
            }
            depth = parent.depth() + 1;
            materializedPath = parent.materializedPath() + organizationId + "/";
        }

        int depthDelta = depth - existing.depth();
        Integer maxDescendantDepth = organizationRepository.findMaxDescendantDepth(
                tenantId, existing.materializedPath());
        int effectiveMaxDepth = maxDescendantDepth != null ? maxDescendantDepth + depthDelta : depth;
        if (depth > 32 || effectiveMaxDepth > 32) {
            throw new IllegalStateException("organization hierarchy depth exceeds maximum allowed of 32");
        }

        boolean ok = organizationRepository.update(
                tenantId,
                organizationId,
                orgCode,
                orgName,
                parentId,
                leaderUserId,
                materializedPath,
                depth,
                expectedVersion);
        if (!ok) {
            throw new IllegalStateException("failed to update organization");
        }

        // DEF-115: Keep descendants' materialized_path and depth consistent so cycle checks and leader chains stay valid.
        if (!existing.materializedPath().equals(materializedPath)) {
            organizationRepository.updateDescendantPaths(
                    tenantId, organizationId, existing.materializedPath(), materializedPath, depthDelta);
        }

        return organizationRepository.findById(tenantId, organizationId)
                .orElseThrow(() -> new IllegalStateException("updated organization could not be reloaded"));
    }
}
