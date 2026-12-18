package cc.ivera.iam.authorization.infrastructure.persistence;

import cc.ivera.iam.authorization.application.port.out.FieldPolicyRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.authorization.infrastructure.persistence.mapper.AuthorizationPolicyMapper;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public final class JdbcFieldPolicyRepository implements FieldPolicyRepository {

    private final AuthorizationPolicyMapper mapper;
    private final PositiveIdGenerator idGenerator;

    public JdbcFieldPolicyRepository(AuthorizationPolicyMapper mapper, PositiveIdGenerator idGenerator) {
        this.mapper = Objects.requireNonNull(mapper);
        this.idGenerator = Objects.requireNonNull(idGenerator);
    }

    @Override
    public long create(long tenantId, long resourceId, long operationId, long fieldId,
                       boolean readable, boolean writable, boolean hidden,
                       Long maskStrategyId, int priority) {
        long id = idGenerator.nextId();
        mapper.insertFieldPolicy(
                id, tenantId, resourceId, operationId, fieldId,
                readable, writable, hidden, maskStrategyId, priority, Instant.now());
        return id;
    }

    @Override
    public List<FieldPolicySummary> listByTenant(long tenantId) {
        return mapper.selectFieldPoliciesByTenant(tenantId).stream()
                .map(row -> new FieldPolicySummary(
                        row.id(), row.resourceId(), row.resourceCode(),
                        row.operationId(), row.operationCode(),
                        row.fieldId(), row.fieldCode(),
                        Boolean.TRUE.equals(row.readable()),
                        Boolean.TRUE.equals(row.writable()),
                        Boolean.TRUE.equals(row.hidden()),
                        row.maskStrategyId(),
                        row.priority() == null ? 0 : row.priority(),
                        row.version()))
                .toList();
    }

    @Override
    public boolean update(long tenantId, long id, boolean readable, boolean writable, boolean hidden,
                          Long maskStrategyId, int priority) {
        return mapper.updateFieldPolicy(
                tenantId, id, readable, writable, hidden, maskStrategyId, priority, Instant.now()) > 0;
    }

    @Override
    public boolean softDelete(long tenantId, long id) {
        return mapper.softDeleteFieldPolicy(tenantId, id, Instant.now()) > 0;
    }
}
