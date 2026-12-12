package cc.ivera.iam.workflow.interfaces.http;

import cc.ivera.iam.workflow.application.service.ManageWorkflowModelUseCase;
import cc.ivera.iam.workflow.application.service.ManageWorkflowRouteUseCase;
import cc.ivera.iam.workflow.domain.model.ApprovalNodeExtension;
import cc.ivera.iam.workflow.domain.model.WorkflowModel;
import cc.ivera.iam.workflow.domain.model.WorkflowRouteBinding;
import cc.ivera.iam.workflow.domain.service.BpmnSecurityValidator;
import cc.ivera.iam.common.web.json.NumericLong;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import cc.ivera.iam.common.web.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@RestController
@RequestMapping("/admin/v1/workflow")
@ConditionalOnProperty(prefix = "iam.workflow", name = "enabled", havingValue = "true")
public class WorkflowModelAdminController {

    private final ManageWorkflowModelUseCase modelUseCase;
    private final ManageWorkflowRouteUseCase routeUseCase;
    private final String activeEngine;

    public WorkflowModelAdminController(
            ManageWorkflowModelUseCase modelUseCase,
            ManageWorkflowRouteUseCase routeUseCase,
            @Value("${iam.workflow.engine:flowable}") String activeEngine) {
        this.modelUseCase = Objects.requireNonNull(modelUseCase);
        this.routeUseCase = Objects.requireNonNull(routeUseCase);
        this.activeEngine = (activeEngine == null || activeEngine.isBlank()) ? "flowable" : activeEngine.trim().toLowerCase();
    }

    @GetMapping("/engine-info")
    @RequirePermission(resource = "workflow-model", operation = "read")
    public ResponseEntity<ApiResponse<EngineInfoDto>> getEngineInfo() {
        String traceId = UUID.randomUUID().toString();
        boolean isNative = "native".equalsIgnoreCase(activeEngine);
        EngineInfoDto dto = new EngineInfoDto(
                isNative ? "NATIVE" : "FLOWABLE",
                isNative ? "IAM 自研多级审批引擎 (Native)" : "Flowable 7.2.0 BPMN 引擎",
                true,
                List.of("OR_SIGN", "AND_SIGN", "QUORUM_COUNT", "QUORUM_PERCENT",
                        "CONDITIONAL_ROUTING", "DEPT_LEADER_CHAIN", "RETURN", "TRANSFER", "BEFORE_ADD_SIGN", "AFTER_ADD_SIGN", "CC"));
        return ResponseEntity.ok(ApiResponse.ok(dto, traceId));
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContextViolation(TrustedContextViolationException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiResponse.error(ex.errorCode(), ex.getMessage(), UUID.randomUUID().toString()));
    }

    @GetMapping("/models")
    @RequirePermission(resource = "workflow-model", operation = "read")
    public ResponseEntity<ApiResponse<List<WorkflowModelDto>>> listModels(
            @RequestParam Long tenantId,
            @RequestParam(required = false) String status,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, tenantId);
        List<WorkflowModelDto> dtos = modelUseCase.listModels(resolvedTenantId, status).stream()
                .map(WorkflowModelDto::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(dtos, traceId));
    }

    @GetMapping("/models/{id}")
    @RequirePermission(resource = "workflow-model", operation = "read")
    public ResponseEntity<ApiResponse<WorkflowModelDto>> getModel(
            @RequestParam Long tenantId,
            @PathVariable Long id,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, tenantId);
        try {
            return ResponseEntity.ok(ApiResponse.ok(WorkflowModelDto.from(modelUseCase.getModel(resolvedTenantId, id)), traceId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(ApiResponse.error("IAM_WORKFLOW_MODEL_NOT_FOUND", ex.getMessage(), traceId));
        }
    }

    @PostMapping("/models/validate")
    @RequirePermission(resource = "workflow-model", operation = "validate")
    public ResponseEntity<ApiResponse<BpmnSecurityValidator.ValidationResult>> validateBpmn(
            @Valid @RequestBody ValidateBpmnRequest request) {
        String traceId = UUID.randomUUID().toString();
        return ResponseEntity.ok(ApiResponse.ok(modelUseCase.validateBpmn(request.bpmnXml()), traceId));
    }

    @PostMapping("/models")
    @RequirePermission(resource = "workflow-model", operation = "create")
    public ResponseEntity<ApiResponse<WorkflowModelDto>> createModel(
            @Valid @RequestBody CreateModelRequest request,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, request.tenantId());
        try {
            WorkflowModel saved = modelUseCase.createModel(
                    resolvedTenantId,
                    request.modelKey(),
                    request.modelName(),
                    request.category(),
                    request.description(),
                    request.bpmnXml());
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(ApiResponse.ok(WorkflowModelDto.from(saved), traceId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error(resolveCode(ex.getMessage(), "IAM_WORKFLOW_BPMN_SECURITY_VIOLATION"),
                            ex.getMessage(), traceId));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiResponse.error(resolveCode(ex.getMessage(), "IAM_WORKFLOW_MODEL_EXISTS"),
                            ex.getMessage(), traceId));
        }
    }

    @PutMapping("/models/{id}")
    @RequirePermission(resource = "workflow-model", operation = "update")
    public ResponseEntity<ApiResponse<WorkflowModelDto>> updateModel(
            @PathVariable Long id,
            @Valid @RequestBody UpdateModelRequest request,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, request.tenantId());
        try {
            WorkflowModel updated = modelUseCase.updateModel(
                    resolvedTenantId,
                    id,
                    request.modelName(),
                    request.category(),
                    request.description(),
                    request.bpmnXml());
            return ResponseEntity.ok(ApiResponse.ok(WorkflowModelDto.from(updated), traceId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error(resolveCode(ex.getMessage(), "IAM_WORKFLOW_BPMN_SECURITY_VIOLATION"),
                            ex.getMessage(), traceId));
        }
    }

    @PostMapping("/models/{id}/publish")
    @RequirePermission(resource = "workflow-model", operation = "publish")
    public ResponseEntity<ApiResponse<WorkflowModelDto>> publishModel(
            @PathVariable Long id,
            @RequestParam Long tenantId,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, tenantId);
        try {
            WorkflowModel published = modelUseCase.publishModel(resolvedTenantId, id);
            return ResponseEntity.ok(ApiResponse.ok(WorkflowModelDto.from(published), traceId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error(resolveCode(ex.getMessage(), "IAM_WORKFLOW_BPMN_SECURITY_VIOLATION"),
                            ex.getMessage(), traceId));
        }
    }

    @PostMapping("/models/{id}/disable")
    @RequirePermission(resource = "workflow-model", operation = "disable")
    public ResponseEntity<ApiResponse<WorkflowModelDto>> disableModel(
            @PathVariable Long id,
            @RequestParam Long tenantId,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, tenantId);
        WorkflowModel disabled = modelUseCase.disableModel(resolvedTenantId, id);
        return ResponseEntity.ok(ApiResponse.ok(WorkflowModelDto.from(disabled), traceId));
    }

    @GetMapping("/routes")
    @RequirePermission(resource = "workflow-model", operation = "read")
    public ResponseEntity<ApiResponse<List<WorkflowRouteDto>>> listRoutes(
            @RequestParam Long tenantId,
            @RequestParam(required = false) String requestType,
            @RequestParam(required = false) String status,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, tenantId);
        List<WorkflowRouteDto> dtos = routeUseCase.listRoutes(resolvedTenantId, requestType, status).stream()
                .map(WorkflowRouteDto::from)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(dtos, traceId));
    }

    @PostMapping("/routes")
    @RequirePermission(resource = "workflow-model", operation = "create-route")
    public ResponseEntity<ApiResponse<WorkflowRouteDto>> createRoute(
            @Valid @RequestBody SaveRouteRequest request,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, request.tenantId());
        try {
            WorkflowRouteBinding saved = routeUseCase.createRoute(
                    resolvedTenantId,
                    request.routeName(),
                    request.requestType(),
                    request.priority() == null ? 100 : request.priority(),
                    request.matchConditionJson(),
                    request.modelKey());
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(ApiResponse.ok(WorkflowRouteDto.from(saved), traceId));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiResponse.error(resolveCode(ex.getMessage(), "IAM_WORKFLOW_MODEL_NOT_PUBLISHED"),
                            ex.getMessage(), traceId));
        } catch (IllegalArgumentException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(ApiResponse.error("IAM_WORKFLOW_ROUTE_INVALID", ex.getMessage(), traceId));
        }
    }

    @PutMapping("/routes/{id}")
    @RequirePermission(resource = "workflow-model", operation = "update-route")
    public ResponseEntity<ApiResponse<WorkflowRouteDto>> updateRoute(
            @PathVariable Long id,
            @Valid @RequestBody SaveRouteRequest request,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, request.tenantId());
        try {
            WorkflowRouteBinding updated = routeUseCase.updateRoute(
                    resolvedTenantId,
                    id,
                    request.routeName(),
                    request.requestType(),
                    request.priority() == null ? 100 : request.priority(),
                    request.matchConditionJson(),
                    request.modelKey(),
                    request.status() == null ? "ACTIVE" : request.status());
            return ResponseEntity.ok(ApiResponse.ok(WorkflowRouteDto.from(updated), traceId));
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(ApiResponse.error(resolveCode(ex.getMessage(), "IAM_WORKFLOW_MODEL_NOT_PUBLISHED"),
                            ex.getMessage(), traceId));
        }
    }

    @DeleteMapping("/routes/{id}")
    @RequirePermission(resource = "workflow-model", operation = "delete-route")
    public ResponseEntity<ApiResponse<Void>> deleteRoute(
            @PathVariable Long id,
            @RequestParam Long tenantId,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, tenantId);
        routeUseCase.deleteRoute(resolvedTenantId, id);
        return ResponseEntity.ok(ApiResponse.ok(null, traceId));
    }

    @PostMapping("/routes/preview")
    @RequirePermission(resource = "workflow-model", operation = "preview-route")
    public ResponseEntity<ApiResponse<RoutePreviewDto>> previewRoute(
            @Valid @RequestBody PreviewRouteRequest request,
            HttpServletRequest servletRequest) {
        String traceId = UUID.randomUUID().toString();
        long resolvedTenantId = TrustedRequestContextResolver.resolveTenantId(servletRequest, request.tenantId());
        var result = routeUseCase.previewRoute(
                resolvedTenantId,
                request.requestType(),
                request.targetId() == null ? 0L : request.targetId(),
                request.durationHours() == null ? 168 : request.durationHours(),
                request.applicantDepartmentId(),
                request.applicantPositionId());
        return ResponseEntity.ok(ApiResponse.ok(RoutePreviewDto.from(result), traceId));
    }

    private static String resolveCode(String message, String fallback) {
        if (message != null && message.contains(":")) {
            String prefix = message.substring(0, message.indexOf(':')).trim();
            if (prefix.startsWith("IAM_")) {
                return prefix;
            }
        }
        return fallback;
    }

    public record EngineInfoDto(
            String engineType,
            String displayName,
            boolean supportsBpmn20,
            List<String> supportedModes) {
    }

    public record ValidateBpmnRequest(@NotBlank String bpmnXml) {
    }

    public record CreateModelRequest(
            @NotNull Long tenantId,
            @NotBlank String modelKey,
            @NotBlank String modelName,
            String category,
            String description,
            @NotBlank String bpmnXml) {
    }

    public record UpdateModelRequest(
            @NotNull Long tenantId,
            String modelName,
            String category,
            String description,
            @NotBlank String bpmnXml) {
    }

    public record SaveRouteRequest(
            @NotNull Long tenantId,
            @NotBlank String routeName,
            @NotBlank String requestType,
            Integer priority,
            String matchConditionJson,
            @NotBlank String modelKey,
            String status) {
    }

    public record PreviewRouteRequest(
            @NotNull Long tenantId,
            @NotBlank String requestType,
            Long targetId,
            Integer durationHours,
            Long applicantDepartmentId,
            Long applicantPositionId) {
    }

    public record WorkflowModelDto(
            String id,
            String tenantId,
            String modelKey,
            String modelName,
            String category,
            String description,
            String bpmnXml,
            String status,
            String latestDeploymentId,
            String latestProcessDefId,
            int latestVersion,
            @NumericLong long version,
            Instant createdAt,
            Instant updatedAt) {

        public static WorkflowModelDto from(WorkflowModel m) {
            return new WorkflowModelDto(
                    Long.toUnsignedString(m.id()),
                    Long.toUnsignedString(m.tenantId()),
                    m.modelKey(),
                    m.modelName(),
                    m.category(),
                    m.description(),
                    m.bpmnXml(),
                    m.status().name(),
                    m.latestDeploymentId(),
                    m.latestProcessDefId(),
                    m.latestVersion(),
                    m.version(),
                    m.createdAt(),
                    m.updatedAt());
        }
    }

    public record WorkflowRouteDto(
            String id,
            String tenantId,
            String routeName,
            String requestType,
            int priority,
            String matchConditionJson,
            String modelKey,
            String processDefinitionKey,
            String status,
            @NumericLong long version,
            Instant createdAt,
            Instant updatedAt) {

        public static WorkflowRouteDto from(WorkflowRouteBinding b) {
            return new WorkflowRouteDto(
                    Long.toUnsignedString(b.id()),
                    Long.toUnsignedString(b.tenantId()),
                    b.routeName(),
                    b.requestType(),
                    b.priority(),
                    b.matchConditionJson(),
                    b.modelKey(),
                    b.processDefinitionKey(),
                    b.status(),
                    b.version(),
                    b.createdAt(),
                    b.updatedAt());
        }
    }

    public record RoutePreviewDto(
            boolean matched,
            String routeName,
            String modelKey,
            String processDefinitionKey,
            List<ApprovalNodeExtension> nodes,
            String blockReason) {

        public static RoutePreviewDto from(ManageWorkflowRouteUseCase.RoutePreviewResult r) {
            return new RoutePreviewDto(
                    r.matched(), r.routeName(), r.modelKey(), r.processDefinitionKey(), r.nodes(), r.blockReason());
        }
    }
}
