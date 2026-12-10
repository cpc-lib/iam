package com.enterprise.iam.workflow.infrastructure.persistence;

import com.enterprise.iam.workflow.application.port.out.WorkflowCcRepository;
import com.enterprise.iam.workflow.domain.model.WorkflowCcRecord;
import com.enterprise.iam.workflow.infrastructure.persistence.mapper.WorkflowPersistenceMapper;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

public final class JdbcWorkflowCcRepository implements WorkflowCcRepository {

    private final WorkflowPersistenceMapper mapper;

    public JdbcWorkflowCcRepository(WorkflowPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public void save(WorkflowCcRecord r) {
        mapper.insertCcRecord(
                r.id(), r.tenantId(), r.processInstanceId(), r.businessKey(),
                r.activityId(), r.activityName(), r.ccUserId(), r.readStatus(), r.createdAt());
    }

    @Override
    public List<WorkflowCcRecord> findByUser(long tenantId, long ccUserId, String readStatus) {
        return mapper.selectCcByUser(tenantId, ccUserId, readStatus).stream()
                .map(row -> new WorkflowCcRecord(
                        row.id(), row.tenantId(), row.processInstanceId(), row.businessKey(),
                        row.activityId(), row.activityName(), row.ccUserId(),
                        row.readStatus(), row.readAt(), row.createdAt()))
                .toList();
    }

    @Override
    public boolean markRead(long tenantId, long id, long ccUserId, Instant readAt) {
        return mapper.markCcRead(tenantId, id, ccUserId, readAt) == 1;
    }
}
