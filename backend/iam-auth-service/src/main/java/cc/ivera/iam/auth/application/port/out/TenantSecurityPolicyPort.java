package cc.ivera.iam.auth.application.port.out;

import java.util.List;
import java.util.Optional;

/**
 * DEF-189: Runtime lookup port for per-tenant security policies ({@code iam_tenant_policy}).
 */
public interface TenantSecurityPolicyPort {

    Optional<TenantSecurityPolicySnapshot> findPolicy(long tenantId);

    record TenantSecurityPolicySnapshot(
            long tenantId,
            int minPasswordLength,
            boolean requirePasswordComplexity,
            int maxLoginFailures,
            int lockoutMinutes,
            int sessionTtlMinutes,
            boolean mfaRequired,
            List<String> allowedIpCidrs) {
    }
}
