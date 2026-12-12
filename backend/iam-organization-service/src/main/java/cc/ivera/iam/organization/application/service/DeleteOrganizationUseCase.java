package cc.ivera.iam.organization.application.service;

import cc.ivera.iam.organization.application.port.out.OrganizationRepository;

import java.util.NoSuchElementException;
import java.util.Objects;

/**
 * Soft-deletes an organization/department node after verifying it has no active children or members (DEF-090).
 */
public class DeleteOrganizationUseCase {

    private final OrganizationRepository organizationRepository;

    public DeleteOrganizationUseCase(OrganizationRepository organizationRepository) {
        this.organizationRepository = Objects.requireNonNull(organizationRepository);
    }

    public void delete(long tenantId, long organizationId, long expectedVersion) {
        if (tenantId <= 0 || organizationId <= 0) {
            throw new IllegalArgumentException("tenantId and organizationId must be positive");
        }
        organizationRepository.findById(tenantId, organizationId)
                .orElseThrow(() -> new NoSuchElementException("organization not found"));
        if (organizationRepository.countChildren(tenantId, organizationId) > 0) {
            throw new IllegalStateException("IAM_ORG_HAS_CHILDREN: cannot delete organization with child departments");
        }
        if (organizationRepository.countMembers(tenantId, organizationId) > 0) {
            throw new IllegalStateException("IAM_ORG_HAS_MEMBERS: cannot delete organization with active members");
        }
        boolean deleted = organizationRepository.delete(tenantId, organizationId, expectedVersion);
        if (!deleted) {
            throw new IllegalStateException("IAM_ORG_VERSION_CONFLICT: organization version mismatch");
        }
    }
}
