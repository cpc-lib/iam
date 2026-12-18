package cc.ivera.iam.identity.application.port.out;

import java.util.Set;

/**
 * Outbound port verifying that referenced department IDs and position IDs belong to the current
 * tenant and are {@code ACTIVE} in {@code iam-organization-service} (SPEC §2.2 invariant #4).
 */
public interface OrganizationTargetValidationPort {

    /**
     * Validates that every department ID and position ID exists in {@code tenantId} and is active.
     * Implementations MUST throw {@code UserAssignmentException(422, IAM_ASSIGNMENT_TARGET_INVALID, ...)}
     * when any target is missing, cross-tenant, or disabled.
     */
    void validateTargets(long tenantId, Set<Long> departmentIds, Set<Long> positionIds);

    static OrganizationTargetValidationPort noop() {
        return (tenantId, departmentIds, positionIds) -> {};
    }
}
