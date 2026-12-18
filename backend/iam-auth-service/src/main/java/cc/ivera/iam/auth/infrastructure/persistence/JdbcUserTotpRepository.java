package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.auth.application.port.out.UserTotpRepository;
import cc.ivera.iam.auth.domain.model.UserTotpFactor;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.MfaAndApiKeyMapper;
import cc.ivera.iam.auth.infrastructure.persistence.row.UserTotpFactorRow;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

public final class JdbcUserTotpRepository implements UserTotpRepository {

    private final MfaAndApiKeyMapper mapper;

    public JdbcUserTotpRepository(MfaAndApiKeyMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public Optional<UserTotpFactor> findByUser(long tenantId, long userId) {
        return Optional.ofNullable(mapper.selectTotpByUser(tenantId, userId))
                .map(JdbcUserTotpRepository::toDomain);
    }

    @Override
    public void upsertPending(long id, long tenantId, long userId, String secretBase32, Instant now) {
        mapper.upsertPendingTotp(id, tenantId, userId, secretBase32, now);
    }

    @Override
    public boolean activate(long tenantId, long userId, long verifiedStep, long expectedVersion, Instant now) {
        return mapper.activateTotp(tenantId, userId, verifiedStep, expectedVersion, now) == 1;
    }

    @Override
    public boolean updateVerifiedStep(long tenantId, long userId, long verifiedStep, long expectedVersion, Instant now) {
        return mapper.updateTotpVerifiedStep(tenantId, userId, verifiedStep, expectedVersion, now) == 1;
    }

    @Override
    public boolean disable(long tenantId, long userId, long expectedVersion, Instant now) {
        return mapper.disableTotp(tenantId, userId, expectedVersion, now) == 1;
    }

    private static UserTotpFactor toDomain(UserTotpFactorRow r) {
        return new UserTotpFactor(
                r.id(), r.tenantId(), r.userId(), r.secretBase32(), r.status(),
                r.lastVerifiedStep(), r.enrolledAt(), r.verifiedAt(), r.version(),
                r.createdAt(), r.updatedAt());
    }
}
