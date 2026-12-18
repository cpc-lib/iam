package cc.ivera.iam.workflow.infrastructure.persistence;

import cc.ivera.iam.workflow.application.port.out.WorkflowRouteBindingRepository;
import cc.ivera.iam.workflow.domain.model.WorkflowRouteBinding;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.WorkflowPersistenceMapper;

import cc.ivera.iam.workflow.infrastructure.persistence.row.WorkflowRouteBindingRow;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class JdbcWorkflowRouteBindingRepository implements WorkflowRouteBindingRepository {

    private final WorkflowPersistenceMapper mapper;

    public JdbcWorkflowRouteBindingRepository(WorkflowPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public WorkflowRouteBinding save(WorkflowRouteBinding b) {
        int rows = mapper.insertRouteBinding(
                b.id(), b.tenantId(), b.routeName(), b.requestType(), b.priority(),
                b.matchConditionJson(), b.modelKey(), b.processDefinitionKey(),
                b.status(), b.version(), b.createdAt());
        if (rows != 1) {
            throw new IllegalStateException("Failed to insert workflow route binding");
        }
        return b;
    }

    @Override
    public Optional<WorkflowRouteBinding> findById(long tenantId, long id) {
        return Optional.ofNullable(mapper.selectRouteBindingById(tenantId, id))
                .map(JdbcWorkflowRouteBindingRepository::toDomain);
    }

    @Override
    public List<WorkflowRouteBinding> findByTenant(long tenantId, String requestType, String status) {
        return mapper.selectRouteBindingsByTenant(tenantId, requestType, status).stream()
                .map(JdbcWorkflowRouteBindingRepository::toDomain)
                .toList();
    }

    @Override
    public List<WorkflowRouteBinding> findActiveByRequestType(long tenantId, String requestType) {
        return mapper.selectActiveRouteBindingsByType(tenantId, requestType).stream()
                .map(JdbcWorkflowRouteBindingRepository::toDomain)
                .toList();
    }

    @Override
    public boolean update(
            long tenantId, long id, String routeName, String requestType, int priority,
            String matchConditionJson, String modelKey, String processDefinitionKey, String status, Instant updatedAt) {
        return mapper.updateRouteBinding(
                tenantId, id, routeName, requestType, priority,
                matchConditionJson, modelKey, processDefinitionKey, status, updatedAt) == 1;
    }

    @Override
    public boolean delete(long tenantId, long id) {
        return mapper.deleteRouteBinding(tenantId, id) == 1;
    }

    private static WorkflowRouteBinding toDomain(WorkflowRouteBindingRow r) {
        return new WorkflowRouteBinding(
                r.id(), r.tenantId(), r.routeName(), r.requestType(), r.priority(),
                r.matchConditionJson(), r.modelKey(), r.processDefinitionKey(),
                r.status(), r.version(), r.createdAt(), r.updatedAt());
    }
}
