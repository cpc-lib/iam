package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.auth.application.port.out.ServiceApiKeyRepository;
import cc.ivera.iam.auth.domain.model.ServiceApiKey;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.MfaAndApiKeyMapper;
import cc.ivera.iam.auth.infrastructure.persistence.row.ServiceApiKeyRow;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class JdbcServiceApiKeyRepository implements ServiceApiKeyRepository {

    private final MfaAndApiKeyMapper mapper;

    public JdbcServiceApiKeyRepository(MfaAndApiKeyMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public void insert(ServiceApiKey k) {
        int inserted = mapper.insertServiceApiKey(
                k.id(), k.tenantId(), k.keyName(), k.keyPrefix(), k.keyHash(),
                k.scopesJson(), k.status(), k.expiresAt(), k.createdBy(), k.createdAt());
        if (inserted != 1) {
            throw new IllegalStateException("service api key insert failed");
        }
    }

    @Override
    public List<ServiceApiKey> listByTenant(long tenantId) {
        return mapper.selectServiceApiKeysByTenant(tenantId).stream()
                .map(JdbcServiceApiKeyRepository::toDomain)
                .toList();
    }

    @Override
    public Optional<ServiceApiKey> findById(long tenantId, long keyId) {
        return Optional.ofNullable(mapper.selectServiceApiKeyById(tenantId, keyId))
                .map(JdbcServiceApiKeyRepository::toDomain);
    }

    @Override
    public Optional<ServiceApiKey> findByHash(long tenantId, String keyHash) {
        return Optional.ofNullable(mapper.selectServiceApiKeyByHash(tenantId, keyHash))
                .map(JdbcServiceApiKeyRepository::toDomain);
    }

    @Override
    public boolean revoke(long tenantId, long keyId, long revokedBy, long expectedVersion, Instant revokedAt) {
        return mapper.revokeServiceApiKey(tenantId, keyId, revokedBy, expectedVersion, revokedAt) == 1;
    }

    @Override
    public void touchLastUsed(long tenantId, long keyId, Instant now) {
        mapper.touchServiceApiKeyLastUsed(tenantId, keyId, now);
    }

    private static ServiceApiKey toDomain(ServiceApiKeyRow r) {
        return new ServiceApiKey(
                r.id(), r.tenantId(), r.keyName(), r.keyPrefix(), r.keyHash(),
                r.scopesJson(), r.status(), r.expiresAt(), r.lastUsedAt(),
                r.createdBy(), r.revokedBy(), r.revokedAt(), r.version(),
                r.createdAt(), r.updatedAt());
    }
}
