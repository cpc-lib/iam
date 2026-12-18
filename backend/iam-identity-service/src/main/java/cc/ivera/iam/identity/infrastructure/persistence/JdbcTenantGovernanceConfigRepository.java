package cc.ivera.iam.identity.infrastructure.persistence;

import cc.ivera.iam.identity.application.port.out.TenantGovernanceConfigRepository;
import cc.ivera.iam.identity.domain.model.TenantPolicy;
import cc.ivera.iam.identity.domain.model.TenantQuota;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.PlatformGovernanceMapper;
import cc.ivera.iam.identity.infrastructure.persistence.row.TenantPolicyRow;
import cc.ivera.iam.identity.infrastructure.persistence.row.TenantQuotaRow;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

public final class JdbcTenantGovernanceConfigRepository implements TenantGovernanceConfigRepository {

    private final PlatformGovernanceMapper mapper;

    public JdbcTenantGovernanceConfigRepository(PlatformGovernanceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public Optional<TenantPolicy> findPolicy(long tenantId) {
        return Optional.ofNullable(mapper.selectTenantPolicy(tenantId))
                .map(JdbcTenantGovernanceConfigRepository::toPolicyDomain);
    }

    @Override
    public void upsertPolicy(TenantPolicy p) {
        Instant now = p.updatedAt() == null ? Instant.now() : p.updatedAt();
        mapper.upsertTenantPolicy(
                p.tenantId(),
                p.minPasswordLength(),
                p.requirePasswordComplexity(),
                p.maxLoginFailures(),
                p.lockoutMinutes(),
                p.sessionTtlMinutes(),
                p.mfaRequired(),
                p.allowedIpCidrs(),
                p.brandName(),
                p.brandLogoUrl(),
                now);
    }

    @Override
    public Optional<TenantQuota> findQuota(long tenantId) {
        return Optional.ofNullable(mapper.selectTenantQuota(tenantId))
                .map(JdbcTenantGovernanceConfigRepository::toQuotaDomain);
    }

    @Override
    public void upsertQuota(TenantQuota q) {
        Instant now = q.updatedAt() == null ? Instant.now() : q.updatedAt();
        mapper.upsertTenantQuota(
                q.tenantId(),
                q.maxUsers(),
                q.maxRoles(),
                q.maxStorageBytes(),
                q.rateLimitRps(),
                now);
    }

    @Override
    public long countActiveUsers(long tenantId) {
        return mapper.countActiveUsersByTenant(tenantId);
    }

    @Override
    public long countActiveRoles(long tenantId) {
        return mapper.countActiveRolesByTenant(tenantId);
    }

    private static TenantPolicy toPolicyDomain(TenantPolicyRow row) {
        return new TenantPolicy(
                row.tenantId(),
                row.minPasswordLength(),
                row.requirePasswordComplexity(),
                row.maxLoginFailures(),
                row.lockoutMinutes(),
                row.sessionTtlMinutes(),
                row.mfaRequired(),
                row.allowedIpCidrs(),
                row.brandName(),
                row.brandLogoUrl(),
                row.version(),
                row.createdAt(),
                row.updatedAt());
    }

    private static TenantQuota toQuotaDomain(TenantQuotaRow row) {
        return new TenantQuota(
                row.tenantId(),
                row.maxUsers(),
                row.maxRoles(),
                row.maxStorageBytes(),
                row.rateLimitRps(),
                row.version(),
                row.createdAt(),
                row.updatedAt());
    }
}
