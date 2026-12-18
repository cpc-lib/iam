package cc.ivera.iam.workflow.infrastructure.persistence;

import cc.ivera.iam.workflow.application.port.out.WorkflowActionLogRepository;
import cc.ivera.iam.workflow.domain.model.WorkflowActionLog;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.WorkflowPersistenceMapper;

import cc.ivera.iam.workflow.infrastructure.persistence.row.WorkflowActionLogRow;
import java.util.List;
import java.util.Objects;

public final class JdbcWorkflowActionLogRepository implements WorkflowActionLogRepository {

    private final WorkflowPersistenceMapper mapper;

    public JdbcWorkflowActionLogRepository(WorkflowPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public void save(WorkflowActionLog log) {
        mapper.insertActionLog(
                log.id(), log.tenantId(), log.processInstanceId(), log.businessKey(),
                log.taskId(), log.activityId(), log.activityName(), log.actionType(),
                log.operatorUserId(), log.targetUserId(), log.comment(), log.detailJson(), log.createdAt());
    }

    @Override
    public List<WorkflowActionLog> findByBusinessKey(long tenantId, String businessKey) {
        return mapper.selectActionLogsByBusinessKey(tenantId, businessKey).stream()
                .map(JdbcWorkflowActionLogRepository::toDomain)
                .toList();
    }

    @Override
    public List<WorkflowActionLog> findByProcessInstanceId(long tenantId, String processInstanceId) {
        return mapper.selectActionLogsByPid(tenantId, processInstanceId).stream()
                .map(JdbcWorkflowActionLogRepository::toDomain)
                .toList();
    }

    private static WorkflowActionLog toDomain(WorkflowActionLogRow r) {
        return new WorkflowActionLog(
                r.id(), r.tenantId(), r.processInstanceId(), r.businessKey(),
                r.taskId(), r.activityId(), r.activityName(), r.actionType(),
                r.operatorUserId(), r.targetUserId(), r.comment(), r.detailJson(), r.createdAt());
    }
}
