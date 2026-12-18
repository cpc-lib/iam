package cc.ivera.iam.authorization.interfaces.http;

import cc.ivera.iam.authorization.application.service.CreateFieldPolicyUseCase;
import cc.ivera.iam.authorization.application.service.DomainInvariantException;
import cc.ivera.iam.authorization.application.service.ListFieldPoliciesUseCase;
import cc.ivera.iam.authorization.application.service.ManageFieldPolicyUseCase;
import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.common.web.json.NumericLong;
import cc.ivera.iam.authorization.interfaces.http.dto.CreateFieldPolicyRequest;
import cc.ivera.iam.authorization.interfaces.http.dto.EntityResponse;
import cc.ivera.iam.observability.trace.TraceContextConstants;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;

@RestController
@RequestMapping("/admin/v1/field-policies")
@ConditionalOnProperty(prefix = "iam.authorization", name = "enabled", havingValue = "true")
public class FieldPolicyController {

    private final CreateFieldPolicyUseCase createFieldPolicyUseCase;
    private final ListFieldPoliciesUseCase listFieldPoliciesUseCase;
    private final ManageFieldPolicyUseCase manageFieldPolicyUseCase;

    public FieldPolicyController(CreateFieldPolicyUseCase createFieldPolicyUseCase) {
        this(createFieldPolicyUseCase, null, null);
    }

    public FieldPolicyController(
            CreateFieldPolicyUseCase createFieldPolicyUseCase,
            ListFieldPoliciesUseCase listFieldPoliciesUseCase) {
        this(createFieldPolicyUseCase, listFieldPoliciesUseCase, null);
    }

    @Autowired
    public FieldPolicyController(
            CreateFieldPolicyUseCase createFieldPolicyUseCase,
            ListFieldPoliciesUseCase listFieldPoliciesUseCase,
            ManageFieldPolicyUseCase manageFieldPolicyUseCase) {
        this.createFieldPolicyUseCase = createFieldPolicyUseCase;
        this.listFieldPoliciesUseCase = listFieldPoliciesUseCase;
        this.manageFieldPolicyUseCase = manageFieldPolicyUseCase;
    }

    @PostMapping
    @RequirePermission(resource = "field-policy", operation = "create")
    public ResponseEntity<ApiResponse<EntityResponse>> create(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @Valid @RequestBody CreateFieldPolicyRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        var result = createFieldPolicyUseCase.create(
                tenantId, request.resourceId(), request.operationId(), request.fieldId(),
                request.readable(), request.writable(), request.hidden(),
                request.maskStrategyId(), request.priority());
        var response = new EntityResponse(result.id(), result.version(), result.status());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(response, traceId));
    }

    /** DEF-178: persistent tenant listing so the console survives page reloads. */
    @GetMapping
    @RequirePermission(resource = "field-policy", operation = "read")
    public ResponseEntity<ApiResponse<List<FieldPolicyResponse>>> list(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        List<FieldPolicyResponse> responses = listFieldPoliciesUseCase.list(tenantId).stream()
                .map(summary -> new FieldPolicyResponse(
                        String.valueOf(summary.id()),
                        String.valueOf(summary.resourceId()),
                        summary.resourceCode(),
                        String.valueOf(summary.operationId()),
                        summary.operationCode(),
                        String.valueOf(summary.fieldId()),
                        summary.fieldCode(),
                        summary.readable(),
                        summary.writable(),
                        summary.hidden(),
                        summary.maskStrategyId() == null ? null : String.valueOf(summary.maskStrategyId()),
                        summary.priority(),
                        summary.version()))
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(responses, traceId));
    }

    /** DEF-178: update an active field policy within the tenant. */
    @PutMapping("/{fieldPolicyId}")
    @RequirePermission(resource = "field-policy", operation = "update")
    public ResponseEntity<ApiResponse<EntityResponse>> update(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long fieldPolicyId,
            @Valid @RequestBody UpdateFieldPolicyRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long actorId = TrustedRequestContextResolver.current(httpRequest)
                .map(TrustedRequestContext::subjectId)
                .orElse(1L);
        String traceId = UUID.randomUUID().toString();
        var result = manageFieldPolicyUseCase.update(
                tenantId, fieldPolicyId, request.readable(), request.writable(),
                request.hidden(), request.maskStrategyId(), request.priority(), actorId);
        var response = new EntityResponse(result.id(), result.permissionVersion(), result.status());
        return ResponseEntity.ok(ApiResponse.ok(response, traceId));
    }

    /** DEF-178: soft-delete (disable) an active field policy within the tenant. */
    @DeleteMapping("/{fieldPolicyId}")
    @RequirePermission(resource = "field-policy", operation = "delete")
    public ResponseEntity<ApiResponse<EntityResponse>> delete(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long fieldPolicyId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long actorId = TrustedRequestContextResolver.current(httpRequest)
                .map(TrustedRequestContext::subjectId)
                .orElse(1L);
        String traceId = UUID.randomUUID().toString();
        var result = manageFieldPolicyUseCase.delete(tenantId, fieldPolicyId, actorId);
        var response = new EntityResponse(result.id(), result.permissionVersion(), result.status());
        return ResponseEntity.ok(ApiResponse.ok(response, traceId));
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(NoSuchElementException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ApiResponse<>(false, "IAM_FIELD_POLICY_NOT_FOUND", null, TraceContextConstants.currentTraceId()));
    }

    @ExceptionHandler(DomainInvariantException.class)
    public ResponseEntity<ApiResponse<Void>> handleDomainInvariant(DomainInvariantException exception) {
        return ResponseEntity.badRequest()
                .body(new ApiResponse<>(false, "IAM_DOMAIN_INVARIANT_VIOLATION", null, TraceContextConstants.currentTraceId()));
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

    public record UpdateFieldPolicyRequest(
            boolean readable,
            boolean writable,
            boolean hidden,
            Long maskStrategyId,
            int priority) {
    }

    public record FieldPolicyResponse(
            String id,
            String resourceId,
            String resourceCode,
            String operationId,
            String operationCode,
            String fieldId,
            String fieldCode,
            boolean readable,
            boolean writable,
            boolean hidden,
            String maskStrategyId,
            int priority,
            @NumericLong long version) {
    }
}
