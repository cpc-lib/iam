package cc.ivera.iam.identity.application.port.out;

import cc.ivera.iam.identity.domain.model.TenantPolicy;
import cc.ivera.iam.identity.domain.model.TenantQuota;

import java.util.Optional;

/**
 * DEF-172: Outbound repository port for tenant security policies, hard quotas, and live usage counts.
 */
public interface TenantGovernanceConfigRepository {

    Optional<TenantPolicy> findPolicy(long tenantId);

    void upsertPolicy(TenantPolicy policy);

    Optional<TenantQuota> findQuota(long tenantId);

    void upsertQuota(TenantQuota quota);

    long countActiveUsers(long tenantId);

    long countActiveRoles(long tenantId);
}
