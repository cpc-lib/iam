package cc.ivera.iam.identity.domain.model;

import java.time.Instant;

/**
 * DEF-172: Tenant-level authentication, password, session, IP allowlist, and branding policy.
 */
public record TenantPolicy(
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

    public TenantPolicy {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        if (minPasswordLength < 8 || minPasswordLength > 128) {
            throw new IllegalArgumentException("minPasswordLength must be between 8 and 128");
        }
        if (maxLoginFailures < 3 || maxLoginFailures > 20) {
            throw new IllegalArgumentException("maxLoginFailures must be between 3 and 20");
        }
        if (lockoutMinutes < 1 || lockoutMinutes > 1440) {
            throw new IllegalArgumentException("lockoutMinutes must be between 1 and 1440");
        }
        if (sessionTtlMinutes < 5 || sessionTtlMinutes > 43200) {
            throw new IllegalArgumentException("sessionTtlMinutes must be between 5 and 43200");
        }
    }

    public static TenantPolicy defaultFor(long tenantId, Instant now) {
        return new TenantPolicy(tenantId, 8, true, 5, 15, 480, false, null, null, null, 0L, now, now);
    }
}
