package cc.ivera.iam.authorization.infrastructure.persistence;

import cc.ivera.iam.authorization.application.port.out.DataScopeRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.authorization.infrastructure.persistence.mapper.AuthorizationPolicyMapper;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public final class JdbcDataScopeRepository implements DataScopeRepository {

    private final AuthorizationPolicyMapper mapper;
    private final PositiveIdGenerator idGenerator;

    public JdbcDataScopeRepository(AuthorizationPolicyMapper mapper, PositiveIdGenerator idGenerator) {
        this.mapper = Objects.requireNonNull(mapper);
        this.idGenerator = Objects.requireNonNull(idGenerator);
    }

    @Override
    public long create(long tenantId, String scopeCode, String scopeName, String scopeType, Long customPolicyId) {
        long id = idGenerator.nextId();
        mapper.insertDataScope(
                id, tenantId, scopeCode, scopeName, scopeType, customPolicyId, Instant.now());
        return id;
    }

    @Override
    public List<DataScopeSummary> listByTenant(long tenantId) {
        return mapper.selectDataScopesByTenant(tenantId).stream()
                .map(row -> new DataScopeSummary(
                        row.id(), row.scopeCode(), row.scopeName(), row.scopeType(),
                        row.customPolicyId(), row.version(), row.createdAt()))
                .toList();
    }

    @Override
    public boolean update(long tenantId, long id, String scopeName, String scopeType, Long customPolicyId) {
        return mapper.updateDataScope(tenantId, id, scopeName, scopeType, customPolicyId, Instant.now()) > 0;
    }

    @Override
    public boolean softDelete(long tenantId, long id) {
        return mapper.softDeleteDataScope(tenantId, id, Instant.now()) > 0;
    }
}
