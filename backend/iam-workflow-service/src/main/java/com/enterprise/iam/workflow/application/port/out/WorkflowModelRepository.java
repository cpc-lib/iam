package com.enterprise.iam.workflow.application.port.out;

import com.enterprise.iam.workflow.domain.model.WorkflowModel;
import com.enterprise.iam.workflow.domain.model.WorkflowModelStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface WorkflowModelRepository {

    WorkflowModel save(WorkflowModel model);

    Optional<WorkflowModel> findById(long tenantId, long id);

    Optional<WorkflowModel> findByKey(long tenantId, String modelKey);

    List<WorkflowModel> findByTenant(long tenantId, String status);

    boolean updateDraft(
            long tenantId,
            long id,
            String modelName,
            String category,
            String description,
            String bpmnXml,
            Instant updatedAt);

    boolean updateDeployment(
            long tenantId,
            long id,
            WorkflowModelStatus status,
            String deploymentId,
            String processDefId,
            int latestVersion,
            Instant updatedAt);

    boolean updateStatus(long tenantId, long id, WorkflowModelStatus status, Instant updatedAt);
}
