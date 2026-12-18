package cc.ivera.iam.sharing.infrastructure.persistence;

import cc.ivera.iam.sharing.application.port.out.GuestShareLinkRepository;
import cc.ivera.iam.sharing.domain.model.GuestShareLink;
import cc.ivera.iam.sharing.infrastructure.persistence.mapper.GuestShareLinkMapper;
import cc.ivera.iam.sharing.infrastructure.persistence.row.GuestShareLinkRow;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class JdbcGuestShareLinkRepository implements GuestShareLinkRepository {

    private final GuestShareLinkMapper mapper;

    public JdbcGuestShareLinkRepository(GuestShareLinkMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public void insert(GuestShareLink link) {
        mapper.insert(
                link.id(),
                link.tenantId(),
                link.resourceType(),
                link.resourceId(),
                link.resourceName(),
                link.createdBy(),
                link.tokenHash(),
                link.passcodeHash(),
                link.maxAccessCount(),
                link.accessCount(),
                link.watermarkEnforced(),
                link.status(),
                link.expiresAt(),
                link.createdAt(),
                link.updatedAt());
    }

    @Override
    public List<GuestShareLink> listByTenant(long tenantId, int limit) {
        return mapper.listByTenant(tenantId, limit).stream()
                .map(JdbcGuestShareLinkRepository::toDomain)
                .toList();
    }

    @Override
    public Optional<GuestShareLink> findById(long tenantId, long linkId) {
        return Optional.ofNullable(mapper.findById(tenantId, linkId))
                .map(JdbcGuestShareLinkRepository::toDomain);
    }

    @Override
    public Optional<GuestShareLink> findByTokenHash(long tenantId, String tokenHash) {
        return Optional.ofNullable(mapper.findByTokenHash(tenantId, tokenHash))
                .map(JdbcGuestShareLinkRepository::toDomain);
    }

    @Override
    public boolean incrementAccessCountIfEligible(long tenantId, long linkId, Instant now) {
        return mapper.incrementAccessCountIfEligible(tenantId, linkId, now) > 0;
    }

    @Override
    public boolean revoke(long tenantId, long linkId, Instant revokedAt) {
        return mapper.revoke(tenantId, linkId, revokedAt) > 0;
    }

    private static GuestShareLink toDomain(GuestShareLinkRow row) {
        return new GuestShareLink(
                row.id(),
                row.tenantId(),
                row.resourceType(),
                row.resourceId(),
                row.resourceName(),
                row.createdBy(),
                row.tokenHash(),
                row.passcodeHash(),
                row.maxAccessCount(),
                row.accessCount(),
                row.watermarkEnforced(),
                row.status(),
                row.expiresAt(),
                row.revokedAt(),
                row.createdAt(),
                row.updatedAt());
    }
}
