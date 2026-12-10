package com.enterprise.iam.workflow.application.port.out;

import com.enterprise.iam.workflow.domain.model.WorkflowInstanceExt;
import com.enterprise.iam.workflow.domain.model.WorkflowInstanceStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface WorkflowInstanceExtRepository {

    WorkflowInstanceExt save(WorkflowInstanceExt instance);

    Optional<WorkflowInstanceExt> findByProcessInstanceId(long tenantId, String processInstanceId);

    Optional<WorkflowInstanceExt> findByBusinessKey(long tenantId, String businessKey);

    List<WorkflowInstanceExt> findByApplicant(long tenantId, long applicantUserId, String status);

    List<WorkflowInstanceExt> findByTenant(long tenantId, String status);

    boolean updateStatus(
            long tenantId,
            String processInstanceId,
            WorkflowInstanceStatus status,
            Instant completedAt);

    boolean updateRevision(
            long tenantId,
            String businessKey,
            String justification,
            int durationHours);
}
