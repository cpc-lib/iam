package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;

public record SodPolicyRow(
        long id,
        long tenantId,
        String policyCode,
        String policyName,
        String description,
        String conflictingRoleIdsJson,
        int maxAllowedRoles,
        String enforcementMode,
        String severity,
        String status,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
