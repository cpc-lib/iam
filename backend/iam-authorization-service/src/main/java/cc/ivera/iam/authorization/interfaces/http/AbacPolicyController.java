package cc.ivera.iam.authorization.interfaces.http;

import cc.ivera.iam.authorization.application.service.AbacPolicyUseCase;
import cc.ivera.iam.authorization.domain.model.AbacPolicy;
import cc.ivera.iam.authorization.domain.model.GrantEffect;
import cc.ivera.iam.authorization.domain.service.ConditionDslEvaluator;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.common.web.json.NumericLong;
import cc.ivera.iam.observability.trace.TraceContextConstants;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@RestController
@RequestMapping("/api/v1/abac-policies")
@ConditionalOnProperty(prefix = "iam.authorization", name = "enabled", havingValue = "true")
public class AbacPolicyController {

    private final AbacPolicyUseCase abacPolicyUseCase;

    public AbacPolicyController(AbacPolicyUseCase abacPolicyUseCase) {
        this.abacPolicyUseCase = Objects.requireNonNull(abacPolicyUseCase, "abacPolicyUseCase must not be null");
    }

    @GetMapping
    @RequirePermission(resource = "abac-policy", operation = "read")
    public ResponseEntity<ApiResponse<List<AbacPolicyResponse>>> list(
            @RequestParam(value = "tenantId", required = false) Long tenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        String traceId = TraceContextConstants.currentTraceId();
        long resolvedTenantId = resolveTenantId(httpRequest, null, tenantId, headerTenantId);
        List<AbacPolicyResponse> responses = abacPolicyUseCase.listByTenant(resolvedTenantId).stream()
                .map(AbacPolicyController::toResponse)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(responses, traceId));
    }

    @PostMapping
    @RequirePermission(resource = "abac-policy", operation = "create")
    public ResponseEntity<ApiResponse<AbacPolicyResponse>> create(
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @Valid @RequestBody CreateAbacPolicyRequest request,
            HttpServletRequest httpRequest) {
        String traceId = TraceContextConstants.currentTraceId();
        long resolvedTenantId = resolveTenantId(httpRequest, request.tenantId(), queryTenantId, headerTenantId);
        Long callerUserId = resolveCallerUserId(httpRequest, headerUserId);
        AbacPolicy saved = abacPolicyUseCase.create(
                resolvedTenantId,
                request.policyCode(),
                request.policyName(),
                request.resourceType(),
                request.operation(),
                request.effect(),
                request.priority(),
                request.conditionExpr(),
                request.description(),
                callerUserId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created(toResponse(saved), traceId));
    }

    @PostMapping("/{id}/status")
    @RequirePermission(resource = "abac-policy", operation = "update-status")
    public ResponseEntity<ApiResponse<AbacPolicyResponse>> updateStatus(
            @PathVariable("id") long id,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @Valid @RequestBody UpdateAbacPolicyStatusRequest request,
            HttpServletRequest httpRequest) {
        String traceId = TraceContextConstants.currentTraceId();
        long resolvedTenantId = resolveTenantId(httpRequest, request.tenantId(), queryTenantId, headerTenantId);
        Long callerUserId = resolveCallerUserId(httpRequest, headerUserId);
        AbacPolicy updated = abacPolicyUseCase.updateStatus(resolvedTenantId, id, request.status(), callerUserId);
        return ResponseEntity.ok(ApiResponse.ok(toResponse(updated), traceId));
    }

    @DeleteMapping("/{id}")
    @RequirePermission(resource = "abac-policy", operation = "delete")
    public ResponseEntity<ApiResponse<Map<String, Object>>> delete(
            @PathVariable("id") long id,
            @RequestParam(value = "tenantId", required = false) Long tenantId,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            HttpServletRequest httpRequest) {
        String traceId = TraceContextConstants.currentTraceId();
        long resolvedTenantId = resolveTenantId(httpRequest, null, tenantId, headerTenantId);
        Long callerUserId = resolveCallerUserId(httpRequest, headerUserId);
        abacPolicyUseCase.delete(resolvedTenantId, id, callerUserId);
        return ResponseEntity.ok(ApiResponse.ok(Map.of("id", String.valueOf(id), "deleted", true), traceId));
    }

    @PostMapping("/evaluate")
    @RequirePermission(resource = "abac-policy", operation = "evaluate")
    public ResponseEntity<ApiResponse<EvaluateConditionResponse>> evaluate(
            @Valid @RequestBody EvaluateConditionRequest request) {
        String traceId = TraceContextConstants.currentTraceId();
        ConditionDslEvaluator.EvaluationResult result = abacPolicyUseCase.evaluateDryRun(
                request.conditionExpr(), request.attributes());
        EvaluateConditionResponse response = new EvaluateConditionResponse(
                result.valid(),
                result.matched(),
                result.tokenCount(),
                result.depth(),
                result.detail());
        return ResponseEntity.ok(ApiResponse.ok(response, traceId));
    }

    @ExceptionHandler(TrustedContextViolationException.class)
    public ResponseEntity<ApiResponse<Void>> handleTrustedContextViolation(
            TrustedContextViolationException exception) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ApiResponse<>(false, exception.errorCode(), null, TraceContextConstants.currentTraceId()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleIllegalArgument(IllegalArgumentException exception) {
        return ResponseEntity.badRequest()
                .body(new ApiResponse<>(false, "IAM_INVALID_REQUEST", null, TraceContextConstants.currentTraceId()));
    }

    private static long resolveTenantId(
            HttpServletRequest request,
            Long bodyTenantId,
            Long queryTenantId,
            Long headerTenantId) {
        long resolved = TrustedRequestContextResolver.resolveTenantId(
                request,
                bodyTenantId != null ? bodyTenantId : (headerTenantId != null ? headerTenantId : queryTenantId));
        if (queryTenantId != null && queryTenantId != resolved) {
            throw new TrustedContextViolationException(
                    "IAM_TENANT_CONTEXT_MISMATCH",
                    "Query tenantId does not match resolved tenant context");
        }
        if (headerTenantId != null && headerTenantId != resolved) {
            throw new TrustedContextViolationException(
                    "IAM_TENANT_CONTEXT_MISMATCH",
                    "Header tenantId does not match resolved tenant context");
        }
        return resolved;
    }

    private static Long resolveCallerUserId(HttpServletRequest request, Long headerUserId) {
        if (TrustedRequestContextResolver.current(request).isPresent()) {
            return TrustedRequestContextResolver.resolveSubjectId(request, headerUserId);
        }
        return headerUserId;
    }

    private static AbacPolicyResponse toResponse(AbacPolicy policy) {
        return new AbacPolicyResponse(
                String.valueOf(policy.id()),
                String.valueOf(policy.tenantId()),
                policy.policyCode(),
                policy.policyName(),
                policy.resourceType(),
                policy.operation(),
                policy.effect().name(),
                policy.priority(),
                policy.conditionExpr(),
                policy.description(),
                policy.status(),
                policy.version(),
                policy.createdAt(),
                policy.updatedAt());
    }

    public record CreateAbacPolicyRequest(
            Long tenantId,
            @NotBlank String policyCode,
            @NotBlank String policyName,
            @NotBlank String resourceType,
            @NotBlank String operation,
            @NotNull GrantEffect effect,
            Integer priority,
            @NotBlank String conditionExpr,
            String description) {
    }

    public record UpdateAbacPolicyStatusRequest(
            Long tenantId,
            @NotBlank String status) {
    }

    public record EvaluateConditionRequest(
            @NotBlank String conditionExpr,
            Map<String, Object> attributes) {
    }

    public record EvaluateConditionResponse(
            boolean valid,
            boolean matched,
            int tokenCount,
            int depth,
            String detail) {
    }

    public record AbacPolicyResponse(
            String id,
            String tenantId,
            String policyCode,
            String policyName,
            String resourceType,
            String operation,
            String effect,
            int priority,
            String conditionExpr,
            String description,
            String status,
            @NumericLong long version,
            Instant createdAt,
            Instant updatedAt) {
    }
}
