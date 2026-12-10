package com.enterprise.iam.workflow.application.service;

import com.enterprise.iam.workflow.application.port.out.FlowableEnginePort;
import com.enterprise.iam.workflow.application.port.out.PositiveIdGenerator;
import com.enterprise.iam.workflow.application.port.out.WorkflowModelRepository;
import com.enterprise.iam.workflow.application.port.out.WorkflowRouteBindingRepository;
import com.enterprise.iam.workflow.domain.model.ApprovalNodeExtension;
import com.enterprise.iam.workflow.domain.model.WorkflowModel;
import com.enterprise.iam.workflow.domain.model.WorkflowModelStatus;
import com.enterprise.iam.workflow.domain.model.WorkflowRouteBinding;
import com.enterprise.iam.workflow.domain.service.RouteConditionMatcher;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class ManageWorkflowRouteUseCase {

    private final WorkflowRouteBindingRepository routeRepository;
    private final WorkflowModelRepository modelRepository;
    private final FlowableEnginePort flowableEnginePort;
    private final RouteConditionMatcher conditionMatcher;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;

    public ManageWorkflowRouteUseCase(
            WorkflowRouteBindingRepository routeRepository,
            WorkflowModelRepository modelRepository,
            FlowableEnginePort flowableEnginePort,
            RouteConditionMatcher conditionMatcher,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this.routeRepository = Objects.requireNonNull(routeRepository);
        this.modelRepository = Objects.requireNonNull(modelRepository);
        this.flowableEnginePort = Objects.requireNonNull(flowableEnginePort);
        this.conditionMatcher = Objects.requireNonNull(conditionMatcher);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
    }

    public List<WorkflowRouteBinding> listRoutes(long tenantId, String requestType, String status) {
        return routeRepository.findByTenant(tenantId, requestType, status);
    }

    public WorkflowRouteBinding createRoute(
            long tenantId,
            String routeName,
            String requestType,
            int priority,
            String matchConditionJson,
            String modelKey) {
        WorkflowModel model = modelRepository.findByKey(tenantId, modelKey)
                .orElseThrow(() -> new IllegalArgumentException("Referenced workflow model not found: " + modelKey));
        if (model.status() != WorkflowModelStatus.PUBLISHED) {
            throw new IllegalStateException("IAM_WORKFLOW_MODEL_NOT_PUBLISHED: model must be PUBLISHED before binding route");
        }
        Instant now = clock.instant();
        WorkflowRouteBinding binding = new WorkflowRouteBinding(
                idGenerator.nextId(),
                tenantId,
                routeName.trim(),
                requestType.trim(),
                priority,
                matchConditionJson,
                model.modelKey(),
                model.modelKey(),
                "ACTIVE",
                1L,
                now,
                now);
        return routeRepository.save(binding);
    }

    public WorkflowRouteBinding updateRoute(
            long tenantId,
            long id,
            String routeName,
            String requestType,
            int priority,
            String matchConditionJson,
            String modelKey,
            String status) {
        WorkflowModel model = modelRepository.findByKey(tenantId, modelKey)
                .orElseThrow(() -> new IllegalArgumentException("Referenced workflow model not found: " + modelKey));
        if ("ACTIVE".equals(status) && model.status() != WorkflowModelStatus.PUBLISHED) {
            throw new IllegalStateException("IAM_WORKFLOW_MODEL_NOT_PUBLISHED: model must be PUBLISHED");
        }
        routeRepository.update(
                tenantId,
                id,
                routeName.trim(),
                requestType.trim(),
                priority,
                matchConditionJson,
                model.modelKey(),
                model.modelKey(),
                status,
                clock.instant());
        return routeRepository.findById(tenantId, id)
                .orElseThrow(() -> new IllegalArgumentException("Route binding not found"));
    }

    public void deleteRoute(long tenantId, long id) {
        routeRepository.delete(tenantId, id);
    }

    public Optional<WorkflowRouteBinding> matchActiveRoute(
            long tenantId,
            String requestType,
            long targetId,
            int durationHours,
            Long applicantDepartmentId,
            Long applicantPositionId) {
        List<WorkflowRouteBinding> activeBindings = routeRepository.findActiveByRequestType(tenantId, requestType);
        for (WorkflowRouteBinding binding : activeBindings) {
            Optional<WorkflowModel> modelOpt = modelRepository.findByKey(tenantId, binding.modelKey());
            if (modelOpt.isEmpty() || modelOpt.get().status() != WorkflowModelStatus.PUBLISHED) {
                continue;
            }
            if (conditionMatcher.matches(
                    binding.matchConditionJson(), targetId, durationHours, applicantDepartmentId, applicantPositionId)) {
                return Optional.of(binding);
            }
        }
        return Optional.empty();
    }

    public RoutePreviewResult previewRoute(
            long tenantId,
            String requestType,
            long targetId,
            int durationHours,
            Long applicantDepartmentId,
            Long applicantPositionId) {
        Optional<WorkflowRouteBinding> matched = matchActiveRoute(
                tenantId, requestType, targetId, durationHours, applicantDepartmentId, applicantPositionId);
        if (matched.isEmpty()) {
            return new RoutePreviewResult(false, null, null, null, List.of(),
                    "IAM_APPROVAL_WORKFLOW_NOT_CONFIGURED: 未配置激活的审批流程，按 Fail-Closed 策略禁止提交");
        }
        WorkflowRouteBinding route = matched.get();
        List<ApprovalNodeExtension> nodes = flowableEnginePort.inspectProcessNodes(tenantId, route.processDefinitionKey());
        return new RoutePreviewResult(
                true,
                route.routeName(),
                route.modelKey(),
                route.processDefinitionKey(),
                nodes,
                null);
    }

    public record RoutePreviewResult(
            boolean matched,
            String routeName,
            String modelKey,
            String processDefinitionKey,
            List<ApprovalNodeExtension> nodes,
            String blockReason) {
    }
}
