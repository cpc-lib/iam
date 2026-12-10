package com.enterprise.iam.workflow.application.port.out;

import com.enterprise.iam.workflow.domain.model.WorkflowRouteBinding;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface WorkflowRouteBindingRepository {

    WorkflowRouteBinding save(WorkflowRouteBinding binding);

    Optional<WorkflowRouteBinding> findById(long tenantId, long id);

    List<WorkflowRouteBinding> findByTenant(long tenantId, String requestType, String status);

    List<WorkflowRouteBinding> findActiveByRequestType(long tenantId, String requestType);

    boolean update(
            long tenantId,
            long id,
            String routeName,
            String requestType,
            int priority,
            String matchConditionJson,
            String modelKey,
            String processDefinitionKey,
            String status,
            Instant updatedAt);

    boolean delete(long tenantId, long id);
}
