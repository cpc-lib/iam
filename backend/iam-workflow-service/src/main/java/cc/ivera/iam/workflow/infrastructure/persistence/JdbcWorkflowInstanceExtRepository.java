package cc.ivera.iam.workflow.infrastructure.persistence;

import cc.ivera.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import cc.ivera.iam.workflow.domain.model.WorkflowInstanceExt;
import cc.ivera.iam.workflow.domain.model.WorkflowInstanceStatus;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.WorkflowPersistenceMapper;

import cc.ivera.iam.workflow.infrastructure.persistence.row.WorkflowInstanceExtRow;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class JdbcWorkflowInstanceExtRepository implements WorkflowInstanceExtRepository {

    private final WorkflowPersistenceMapper mapper;

    public JdbcWorkflowInstanceExtRepository(WorkflowPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public WorkflowInstanceExt save(WorkflowInstanceExt e) {
        int rows = mapper.insertInstanceExt(
                e.id(), e.tenantId(), e.processInstanceId(), e.processDefinitionId(),
                e.workflowKey(), e.workflowVersion(), e.businessKey(), e.requestType(),
                e.applicantUserId(), e.targetId(), e.targetName(), e.justification(),
                e.durationHours(), e.status().name(), e.startedAt(), e.version());
        if (rows != 1) {
            throw new IllegalStateException("Failed to insert workflow instance ext");
        }
        return e;
    }

    @Override
    public Optional<WorkflowInstanceExt> findByProcessInstanceId(long tenantId, String processInstanceId) {
        return Optional.ofNullable(mapper.selectInstanceExtByPid(tenantId, processInstanceId))
                .map(JdbcWorkflowInstanceExtRepository::toDomain);
    }

    @Override
    public Optional<WorkflowInstanceExt> findByBusinessKey(long tenantId, String businessKey) {
        return Optional.ofNullable(mapper.selectInstanceExtByBusinessKey(tenantId, businessKey))
                .map(JdbcWorkflowInstanceExtRepository::toDomain);
    }

    @Override
    public List<WorkflowInstanceExt> findByApplicant(long tenantId, long applicantUserId, String status) {
        return mapper.selectInstanceExtByApplicant(tenantId, applicantUserId, status).stream()
                .map(JdbcWorkflowInstanceExtRepository::toDomain)
                .toList();
    }

    @Override
    public List<WorkflowInstanceExt> findByTenant(long tenantId, String status) {
        return mapper.selectInstanceExtByTenant(tenantId, status).stream()
                .map(JdbcWorkflowInstanceExtRepository::toDomain)
                .toList();
    }

    @Override
    public boolean updateStatus(long tenantId, String processInstanceId, WorkflowInstanceStatus status, Instant completedAt) {
        return mapper.updateInstanceExtStatus(tenantId, processInstanceId, status.name(), completedAt) == 1;
    }

    @Override
    public boolean updateRevision(long tenantId, String businessKey, String justification, int durationHours) {
        return mapper.updateInstanceExtRevision(tenantId, businessKey, justification, durationHours) == 1;
    }

    private static WorkflowInstanceExt toDomain(WorkflowInstanceExtRow r) {
        return new WorkflowInstanceExt(
                r.id(), r.tenantId(), r.processInstanceId(), r.processDefinitionId(),
                r.workflowKey(), r.workflowVersion(), r.businessKey(), r.requestType(),
                r.applicantUserId(), r.targetId(), r.targetName(), r.justification(),
                r.durationHours(), WorkflowInstanceStatus.valueOf(r.status()),
                r.startedAt(), r.completedAt(), r.version());
    }
}
