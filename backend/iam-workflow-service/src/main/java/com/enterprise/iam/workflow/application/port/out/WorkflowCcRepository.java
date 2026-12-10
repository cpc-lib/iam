package com.enterprise.iam.workflow.application.port.out;

import com.enterprise.iam.workflow.domain.model.WorkflowCcRecord;

import java.time.Instant;
import java.util.List;

public interface WorkflowCcRepository {

    void save(WorkflowCcRecord record);

    List<WorkflowCcRecord> findByUser(long tenantId, long ccUserId, String readStatus);

    boolean markRead(long tenantId, long id, long ccUserId, Instant readAt);
}
