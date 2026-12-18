package cc.ivera.iam.authorization.interfaces.http;

import cc.ivera.iam.authorization.application.service.CreateDataScopeUseCase;
import cc.ivera.iam.authorization.application.service.ListDataScopesUseCase;
import cc.ivera.iam.authorization.application.service.ManageDataScopeUseCase;
import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.common.web.json.NumericLong;
import cc.ivera.iam.authorization.interfaces.http.dto.CreateDataScopeRequest;
import cc.ivera.iam.authorization.interfaces.http.dto.EntityResponse;
import cc.ivera.iam.observability.trace.TraceContextConstants;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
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
@RequestMapping("/admin/v1/data-scopes")
@ConditionalOnProperty(prefix = "iam.authorization", name = "enabled", havingValue = "true")
public class DataScopeController {

    private final CreateDataScopeUseCase createDataScopeUseCase;
    private final ListDataScopesUseCase listDataScopesUseCase;
    private final ManageDataScopeUseCase manageDataScopeUseCase;

    public DataScopeController(CreateDataScopeUseCase createDataScopeUseCase) {
        this(createDataScopeUseCase, null, null);
    }

    public DataScopeController(
            CreateDataScopeUseCase createDataScopeUseCase,
            ListDataScopesUseCase listDataScopesUseCase) {
        this(createDataScopeUseCase, listDataScopesUseCase, null);
    }

    @Autowired
    public DataScopeController(
            CreateDataScopeUseCase createDataScopeUseCase,
            ListDataScopesUseCase listDataScopesUseCase,
            ManageDataScopeUseCase manageDataScopeUseCase) {
        this.createDataScopeUseCase = createDataScopeUseCase;
        this.listDataScopesUseCase = listDataScopesUseCase;
        this.manageDataScopeUseCase = manageDataScopeUseCase;
    }

    @PostMapping
    @RequirePermission(resource = "data-scope", operation = "create")
    public ResponseEntity<ApiResponse<EntityResponse>> create(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @Valid @RequestBody CreateDataScopeRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        var result = createDataScopeUseCase.create(
                tenantId, request.scopeCode(), request.scopeName(), request.scopeType(), request.customPolicyId());
        var response = new EntityResponse(result.id(), result.version(), result.status());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created(response, traceId));
    }

    /** DEF-178: persistent tenant listing so the console survives page reloads. */
    @GetMapping
    @RequirePermission(resource = "data-scope", operation = "read")
    public ResponseEntity<ApiResponse<List<DataScopeResponse>>> list(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        List<DataScopeResponse> responses = listDataScopesUseCase.list(tenantId).stream()
                .map(summary -> new DataScopeResponse(
                        String.valueOf(summary.id()),
                        summary.scopeCode(),
                        summary.scopeName(),
                        summary.scopeType(),
                        summary.customPolicyId() == null ? null : String.valueOf(summary.customPolicyId()),
                        summary.version(),
                        summary.createdAt() == null ? null : summary.createdAt().toString()))
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(responses, traceId));
    }

    /** DEF-178: update an active data scope within the tenant. */
    @PutMapping("/{dataScopeId}")
    @RequirePermission(resource = "data-scope", operation = "update")
    public ResponseEntity<ApiResponse<EntityResponse>> update(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long dataScopeId,
            @Valid @RequestBody UpdateDataScopeRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long actorId = TrustedRequestContextResolver.current(httpRequest)
                .map(TrustedRequestContext::subjectId)
                .orElse(1L);
        String traceId = UUID.randomUUID().toString();
        var result = manageDataScopeUseCase.update(
                tenantId, dataScopeId, request.scopeName(), request.scopeType(), request.customPolicyId(), actorId);
        var response = new EntityResponse(result.id(), result.permissionVersion(), result.status());
        return ResponseEntity.ok(ApiResponse.ok(response, traceId));
    }

    /** DEF-178: soft-delete an active data scope within the tenant. */
    @DeleteMapping("/{dataScopeId}")
    @RequirePermission(resource = "data-scope", operation = "delete")
    public ResponseEntity<ApiResponse<EntityResponse>> delete(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long dataScopeId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long actorId = TrustedRequestContextResolver.current(httpRequest)
                .map(TrustedRequestContext::subjectId)
                .orElse(1L);
        String traceId = UUID.randomUUID().toString();
        var result = manageDataScopeUseCase.delete(tenantId, dataScopeId, actorId);
        var response = new EntityResponse(result.id(), result.permissionVersion(), result.status());
        return ResponseEntity.ok(ApiResponse.ok(response, traceId));
    }

    @ExceptionHandler(NoSuchElementException.class)
    public ResponseEntity<ApiResponse<Void>> handleNotFound(NoSuchElementException exception) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ApiResponse<>(false, "IAM_DATA_SCOPE_NOT_FOUND", null, TraceContextConstants.currentTraceId()));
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

    public record UpdateDataScopeRequest(
            @NotBlank @Size(max = 128) String scopeName,
            @NotNull String scopeType,
            Long customPolicyId) {
    }

    public record DataScopeResponse(
            String id,
            String scopeCode,
            String scopeName,
            String scopeType,
            String customPolicyId,
            @NumericLong long version,
            String createdAt) {
    }
}
