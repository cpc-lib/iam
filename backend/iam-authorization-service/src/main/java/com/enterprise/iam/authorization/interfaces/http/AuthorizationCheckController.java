package com.enterprise.iam.authorization.interfaces.http;

import com.enterprise.iam.authorization.application.service.AuthorizationCheckUseCase;
import com.enterprise.iam.authorization.application.service.BootstrapTenantPermissionsUseCase;
import com.enterprise.iam.authorization.application.service.ExplainDecisionUseCase;
import com.enterprise.iam.authorization.application.service.PermissionCodeCheckUseCase;
import com.enterprise.iam.authorization.domain.model.AuthorizationRequest;
import com.enterprise.iam.authorization.domain.model.AuthorizationResult;
import com.enterprise.iam.authorization.interfaces.http.dto.ApiResponse;
import com.enterprise.iam.authorization.interfaces.http.dto.AuthorizationCheckRequest;
import com.enterprise.iam.authorization.interfaces.http.dto.AuthorizationCheckResponse;
import com.enterprise.iam.authorization.interfaces.http.dto.AuthorizationCodeCheckRequest;
import com.enterprise.iam.authorization.interfaces.http.dto.BatchAuthorizationCheckRequest;
import com.enterprise.iam.authorization.interfaces.http.dto.BatchAuthorizationCheckResponse;
import com.enterprise.iam.observability.metrics.IamSecurityMetrics;
import com.enterprise.iam.observability.trace.TraceContextConstants;
import com.enterprise.iam.security.delegation.TrustedContextViolationException;
import com.enterprise.iam.security.delegation.TrustedRequestContextResolver;
import com.enterprise.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@ConditionalOnProperty(prefix = "iam.authorization", name = "enabled", havingValue = "true")
public class AuthorizationCheckController {

    private final AuthorizationCheckUseCase authorizationCheckUseCase;
    private final ExplainDecisionUseCase explainDecisionUseCase;
    private final PermissionCodeCheckUseCase permissionCodeCheckUseCase;
    private final BootstrapTenantPermissionsUseCase bootstrapTenantPermissionsUseCase;
    private final IamSecurityMetrics securityMetrics;

    public AuthorizationCheckController(
            AuthorizationCheckUseCase authorizationCheckUseCase,
            ExplainDecisionUseCase explainDecisionUseCase,
            PermissionCodeCheckUseCase permissionCodeCheckUseCase) {
        this(authorizationCheckUseCase, explainDecisionUseCase, permissionCodeCheckUseCase, null, (IamSecurityMetrics) null);
    }

    public AuthorizationCheckController(
            AuthorizationCheckUseCase authorizationCheckUseCase,
            ExplainDecisionUseCase explainDecisionUseCase,
            PermissionCodeCheckUseCase permissionCodeCheckUseCase,
            BootstrapTenantPermissionsUseCase bootstrapTenantPermissionsUseCase) {
        this(authorizationCheckUseCase, explainDecisionUseCase, permissionCodeCheckUseCase,
                bootstrapTenantPermissionsUseCase, (IamSecurityMetrics) null);
    }

    @Autowired
    public AuthorizationCheckController(
            AuthorizationCheckUseCase authorizationCheckUseCase,
            ExplainDecisionUseCase explainDecisionUseCase,
            PermissionCodeCheckUseCase permissionCodeCheckUseCase,
            BootstrapTenantPermissionsUseCase bootstrapTenantPermissionsUseCase,
            ObjectProvider<IamSecurityMetrics> securityMetricsProvider) {
        this(authorizationCheckUseCase, explainDecisionUseCase, permissionCodeCheckUseCase,
                bootstrapTenantPermissionsUseCase,
                securityMetricsProvider == null ? null : securityMetricsProvider.getIfAvailable());
    }

    public AuthorizationCheckController(
            AuthorizationCheckUseCase authorizationCheckUseCase,
            ExplainDecisionUseCase explainDecisionUseCase,
            PermissionCodeCheckUseCase permissionCodeCheckUseCase,
            BootstrapTenantPermissionsUseCase bootstrapTenantPermissionsUseCase,
            IamSecurityMetrics securityMetrics) {
        this.authorizationCheckUseCase = authorizationCheckUseCase;
        this.explainDecisionUseCase = explainDecisionUseCase;
        this.permissionCodeCheckUseCase = permissionCodeCheckUseCase;
        this.bootstrapTenantPermissionsUseCase = bootstrapTenantPermissionsUseCase;
        this.securityMetrics = securityMetrics;
    }

    @PostMapping("/internal/v1/authorization/check")
    public ResponseEntity<ApiResponse<AuthorizationCheckResponse>> check(
            @Valid @RequestBody AuthorizationCheckRequest request) {
        String traceId = TraceContextConstants.currentTraceId();
        long startNanos = System.nanoTime();
        AuthorizationResult result =
                authorizationCheckUseCase.check(toDomainRequest(request));
        recordPdpOutcome(result, startNanos);
        AuthorizationCheckResponse response = AuthorizationCheckResponse.fromResult(result);
        return ResponseEntity.ok(ApiResponse.ok(response, traceId));
    }

    @PostMapping("/internal/v1/authorization/batch-check")
    public ResponseEntity<ApiResponse<BatchAuthorizationCheckResponse>> batchCheck(
            @Valid @RequestBody BatchAuthorizationCheckRequest request) {
        String traceId = TraceContextConstants.currentTraceId();
        List<AuthorizationCheckResponse> results = request.checks().stream()
                .map(this::toDomainRequest)
                .map(authorizationCheckUseCase::check)
                .map(AuthorizationCheckResponse::fromResult)
                .toList();
        return ResponseEntity.ok(
                ApiResponse.ok(new BatchAuthorizationCheckResponse(results), traceId));
    }

    @PostMapping("/internal/v1/authorization/check-by-code")
    public ResponseEntity<ApiResponse<AuthorizationCheckResponse>> checkByCode(
            @Valid @RequestBody AuthorizationCodeCheckRequest request) {
        String traceId = TraceContextConstants.currentTraceId();
        long startNanos = System.nanoTime();
        AuthorizationResult result = permissionCodeCheckUseCase.check(
                request.tenantId(),
                request.subjectId(),
                request.sessionId(),
                request.resourceCode(),
                request.operationCode(),
                request.resourceInstanceId(),
                request.requestId(),
                request.context());
        recordPdpOutcome(result, startNanos);
        return ResponseEntity.ok(ApiResponse.ok(AuthorizationCheckResponse.fromResult(result), traceId));
    }

    @PostMapping("/internal/v1/authorization/tenants/{tenantId}/bootstrap-permissions")
    public ResponseEntity<ApiResponse<Map<String, Object>>> bootstrapTenantPermissions(
            @PathVariable long tenantId,
            @Valid @RequestBody BootstrapTenantPermissionsRequest request) {
        String traceId = TraceContextConstants.currentTraceId();
        if (bootstrapTenantPermissionsUseCase == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new ApiResponse<>(false, "IAM_AUTHZ_BOOTSTRAP_UNAVAILABLE", null, traceId));
        }
        int grantedCount = bootstrapTenantPermissionsUseCase.bootstrap(tenantId, request.adminRoleId());
        return ResponseEntity.ok(ApiResponse.ok(
                Map.of(
                        "tenantId", String.valueOf(tenantId),
                        "adminRoleId", String.valueOf(request.adminRoleId()),
                        "grantedPermissions", grantedCount),
                traceId));
    }

    private AuthorizationRequest toDomainRequest(AuthorizationCheckRequest request) {
        return new AuthorizationRequest(
                request.tenantId(),
                request.subjectId(),
                request.sessionId(),
                request.resourceId(),
                request.operationId(),
                request.resourceInstanceId(),
                request.permissionVersion(),
                request.requestId(),
                request.context());
    }

    @GetMapping("/internal/v1/authorization/decisions/{decisionId}/explain")
    public ResponseEntity<ApiResponse<ExplainDecisionUseCase.ExplainResponse>> explainInternal(
            @PathVariable long decisionId) {
        String traceId = TraceContextConstants.currentTraceId();
        Optional<ExplainDecisionUseCase.ExplainResponse> result = explainDecisionUseCase.explain(decisionId);
        return result
                .map(r -> ResponseEntity.ok(ApiResponse.ok(r, traceId)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(new ApiResponse<>(false, "IAM_AUTHZ_DECISION_NOT_FOUND", null, traceId)));
    }

    @GetMapping("/admin/v1/authorization/decisions/{decisionId}/explain")
    @RequirePermission(resource = "authorization", operation = "explain")
    public ResponseEntity<ApiResponse<ExplainDecisionUseCase.ExplainResponse>> explainAdmin(
            @PathVariable long decisionId,
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, queryTenantId);
        String traceId = TraceContextConstants.currentTraceId();
        Optional<ExplainDecisionUseCase.ExplainResponse> result =
                explainDecisionUseCase.explainForTenant(tenantId, decisionId);
        return result
                .map(r -> ResponseEntity.ok(ApiResponse.ok(r, traceId)))
                .orElseGet(() -> ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(new ApiResponse<>(false, "IAM_AUTHZ_DECISION_NOT_FOUND", null, traceId)));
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

    private void recordPdpOutcome(AuthorizationResult result, long startNanos) {
        if (securityMetrics != null && result != null) {
            Duration elapsed = Duration.ofNanos(Math.max(0L, System.nanoTime() - startNanos));
            securityMetrics.recordPdpDecision(
                    result.decision().name(),
                    result.reason().name(),
                    elapsed);
        }
    }

    public record BootstrapTenantPermissionsRequest(@Positive long adminRoleId) {
    }
}
