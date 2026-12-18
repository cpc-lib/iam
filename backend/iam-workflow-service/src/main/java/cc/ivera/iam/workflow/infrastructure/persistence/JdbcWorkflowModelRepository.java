package cc.ivera.iam.workflow.infrastructure.persistence;

import cc.ivera.iam.workflow.application.port.out.WorkflowModelRepository;
import cc.ivera.iam.workflow.domain.model.WorkflowModel;
import cc.ivera.iam.workflow.domain.model.WorkflowModelStatus;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.WorkflowPersistenceMapper;

import cc.ivera.iam.workflow.infrastructure.persistence.row.WorkflowModelRow;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class JdbcWorkflowModelRepository implements WorkflowModelRepository {

    private final WorkflowPersistenceMapper mapper;

    public JdbcWorkflowModelRepository(WorkflowPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public WorkflowModel save(WorkflowModel model) {
        int rows = mapper.insertModel(
                model.id(), model.tenantId(), model.modelKey(), model.modelName(),
                model.category(), model.description(), model.bpmnXml(),
                model.status().name(), model.latestVersion(), model.version(), model.createdAt());
        if (rows != 1) {
            throw new IllegalStateException("Failed to insert workflow model");
        }
        return model;
    }

    @Override
    public Optional<WorkflowModel> findById(long tenantId, long id) {
        return Optional.ofNullable(mapper.selectModelById(tenantId, id)).map(JdbcWorkflowModelRepository::toDomain);
    }

    @Override
    public Optional<WorkflowModel> findByKey(long tenantId, String modelKey) {
        return Optional.ofNullable(mapper.selectModelByKey(tenantId, modelKey)).map(JdbcWorkflowModelRepository::toDomain);
    }

    @Override
    public List<WorkflowModel> findByTenant(long tenantId, String status) {
        return mapper.selectModelsByTenant(tenantId, status).stream()
                .map(JdbcWorkflowModelRepository::toDomain)
                .toList();
    }

    @Override
    public boolean updateDraft(long tenantId, long id, String modelName, String category, String description, String bpmnXml, Instant updatedAt) {
        return mapper.updateModelDraft(tenantId, id, modelName, category, description, bpmnXml, updatedAt) == 1;
    }

    @Override
    public boolean updateDeployment(long tenantId, long id, WorkflowModelStatus status, String deploymentId, String processDefId, int latestVersion, Instant updatedAt) {
        return mapper.updateModelDeployment(tenantId, id, status.name(), deploymentId, processDefId, latestVersion, updatedAt) == 1;
    }

    @Override
    public boolean updateStatus(long tenantId, long id, WorkflowModelStatus status, Instant updatedAt) {
        return mapper.updateModelStatus(tenantId, id, status.name(), updatedAt) == 1;
    }

    private static WorkflowModel toDomain(WorkflowModelRow r) {
        return new WorkflowModel(
                r.id(), r.tenantId(), r.modelKey(), r.modelName(), r.category(), r.description(),
                r.bpmnXml(), WorkflowModelStatus.valueOf(r.status()),
                r.latestDeploymentId(), r.latestProcessDefId(), r.latestVersion(),
                r.version(), r.createdAt(), r.updatedAt());
    }
}
