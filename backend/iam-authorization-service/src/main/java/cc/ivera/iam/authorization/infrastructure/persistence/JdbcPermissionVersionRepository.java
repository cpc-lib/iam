package cc.ivera.iam.authorization.infrastructure.persistence;

import cc.ivera.iam.authorization.application.port.out.PermissionVersionRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.common.core.id.TimeOrderedPositiveIdGenerator;
import cc.ivera.iam.authorization.infrastructure.persistence.mapper.AuthorizationPolicyMapper;

import java.time.Clock;
import java.util.Objects;

public final class JdbcPermissionVersionRepository implements PermissionVersionRepository {

    private final AuthorizationPolicyMapper mapper;
    private final PositiveIdGenerator idGenerator;

    public JdbcPermissionVersionRepository(AuthorizationPolicyMapper mapper) {
        this(mapper, new TimeOrderedPositiveIdGenerator(Clock.systemUTC(), 4));
    }

    public JdbcPermissionVersionRepository(
            AuthorizationPolicyMapper mapper,
            PositiveIdGenerator idGenerator) {
        this.mapper = Objects.requireNonNull(mapper);
        this.idGenerator = Objects.requireNonNull(idGenerator);
    }

    @Override
    public long getTenantPermissionVersion(long tenantId) {
        Long version = mapper.selectTenantPermissionVersion(tenantId);
        return version != null ? version : 0L;
    }

    @Override
    public long incrementTenantPermissionVersion(long tenantId, String reason) {
        long id = idGenerator.nextId();
        mapper.upsertTenantPermissionVersion(id, tenantId, reason);
        Long version = mapper.selectTenantPermissionVersion(tenantId);
        return version != null ? version : 1L;
    }
}
