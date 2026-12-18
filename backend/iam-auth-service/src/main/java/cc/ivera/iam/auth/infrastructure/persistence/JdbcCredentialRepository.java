package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.auth.application.port.out.CredentialRepository;
import cc.ivera.iam.auth.domain.model.CredentialSnapshot;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;

import cc.ivera.iam.auth.infrastructure.persistence.row.CredentialRow;
import java.util.Objects;
import java.util.Optional;

public final class JdbcCredentialRepository implements CredentialRepository {

    private final AuthPersistenceMapper mapper;

    public JdbcCredentialRepository(AuthPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public Optional<CredentialSnapshot> findByTenantAndUser(long tenantId, long userId) {
        CredentialRow row = mapper.findCredential(tenantId, userId);
        return Optional.ofNullable(row).map(credential -> {
            boolean resetRequired = "RESET_REQUIRED".equals(credential.status());
            boolean authenticatable = "ACTIVE".equals(credential.status()) || resetRequired;
            return new CredentialSnapshot(
                    credential.tenantId(),
                    credential.userId(),
                    credential.passwordPhc(),
                    authenticatable,
                    resetRequired,
                    credential.lockUntil());
        });
    }

    @Override
    public void performEnumerationResistantDummyLookup(String tenantCode) {
        mapper.performEnumerationResistantDummyLookup();
    }
}
