package cc.ivera.iam.auth.application.port.out;

import cc.ivera.iam.auth.domain.model.ServiceApiKey;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ServiceApiKeyRepository {

    void insert(ServiceApiKey key);

    List<ServiceApiKey> listByTenant(long tenantId);

    Optional<ServiceApiKey> findById(long tenantId, long keyId);

    Optional<ServiceApiKey> findByHash(long tenantId, String keyHash);

    boolean revoke(long tenantId, long keyId, long revokedBy, long expectedVersion, Instant revokedAt);

    void touchLastUsed(long tenantId, long keyId, Instant now);
}
