package cc.ivera.iam.auth.infrastructure.persistence;

import cc.ivera.iam.auth.application.port.out.LoginIdentityDirectory;
import cc.ivera.iam.auth.domain.model.IdentityType;
import cc.ivera.iam.auth.domain.model.ResolvedLoginIdentity;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;

import cc.ivera.iam.auth.infrastructure.persistence.row.LoginIdentityRow;
import java.util.Objects;
import java.util.Optional;

/** Resolves login identity from the auth-local identity projection. */
public final class JdbcLoginIdentityDirectory implements LoginIdentityDirectory {

    private final AuthPersistenceMapper mapper;

    public JdbcLoginIdentityDirectory(AuthPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public Optional<ResolvedLoginIdentity> findByTenantAndIdentity(
            String tenantCode, IdentityType identityType, String normalizedIdentity) {
        LoginIdentityRow row = mapper.findLoginIdentityFromProjection(
                tenantCode, identityType.name(), normalizedIdentity);
        return Optional.ofNullable(row).map(identity -> new ResolvedLoginIdentity(
                identity.tenantId(),
                identity.userId(),
                "ACTIVE".equals(identity.userStatus())));
    }
}
