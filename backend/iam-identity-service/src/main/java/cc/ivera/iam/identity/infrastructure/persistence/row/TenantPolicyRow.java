package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;

public record TenantPolicyRow(
        long tenantId,
        int minPasswordLength,
        boolean requirePasswordComplexity,
        int maxLoginFailures,
        int lockoutMinutes,
        int sessionTtlMinutes,
        boolean mfaRequired,
        String allowedIpCidrs,
        String brandName,
        String brandLogoUrl,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
