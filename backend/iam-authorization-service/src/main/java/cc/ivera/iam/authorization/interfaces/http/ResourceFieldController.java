package cc.ivera.iam.authorization.interfaces.http;

import cc.ivera.iam.authorization.application.port.out.ResourceFieldRepository.ResourceFieldInput;
import cc.ivera.iam.authorization.application.service.ListResourceFieldsUseCase;
import cc.ivera.iam.authorization.application.service.ReplaceResourceFieldsUseCase;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.common.web.json.NumericLong;
import cc.ivera.iam.authorization.interfaces.http.dto.EntityResponse;
import cc.ivera.iam.authorization.interfaces.http.dto.ReplaceResourceFieldsRequest;
import cc.ivera.iam.observability.trace.TraceContextConstants;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.HttpStatus;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/admin/v1/resources")
@ConditionalOnProperty(prefix = "iam.authorization", name = "enabled", havingValue = "true")
public class ResourceFieldController {

    private final ReplaceResourceFieldsUseCase replaceResourceFieldsUseCase;
    private final ListResourceFieldsUseCase listResourceFieldsUseCase;

    public ResourceFieldController(ReplaceResourceFieldsUseCase replaceResourceFieldsUseCase) {
        this(replaceResourceFieldsUseCase, null);
    }

    @Autowired
    public ResourceFieldController(
            ReplaceResourceFieldsUseCase replaceResourceFieldsUseCase,
            ListResourceFieldsUseCase listResourceFieldsUseCase) {
        this.replaceResourceFieldsUseCase = replaceResourceFieldsUseCase;
        this.listResourceFieldsUseCase = listResourceFieldsUseCase;
    }

    @PutMapping("/{resourceId}/fields")
    @RequirePermission(resource = "resource-field", operation = "replace")
    public ResponseEntity<ApiResponse<EntityResponse>> replaceFields(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long resourceId,
            @Valid @RequestBody ReplaceResourceFieldsRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        var inputs = request.fields().stream()
                .map(f -> new ResourceFieldInput(
                        f.fieldCode(), f.propertyPath(), f.columnName(),
                        f.dataType(), f.sensitiveLevel(), f.systemManaged()))
                .toList();
        var result = replaceResourceFieldsUseCase.replace(
                tenantId, resourceId, inputs, request.resourceVersion());
        var response = new EntityResponse(result.id(), result.version(), result.status());
        return ResponseEntity.ok(ApiResponse.ok(response, traceId));
    }

    /** DEF-178: persistent listing of a resource's declared fields. */
    @GetMapping("/{resourceId}/fields")
    @RequirePermission(resource = "resource-field", operation = "read")
    public ResponseEntity<ApiResponse<List<ResourceFieldResponse>>> listFields(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long resourceId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        List<ResourceFieldResponse> responses = listResourceFieldsUseCase.list(tenantId, resourceId).stream()
                .map(summary -> new ResourceFieldResponse(
                        String.valueOf(summary.id()),
                        String.valueOf(summary.resourceId()),
                        summary.fieldCode(),
                        summary.propertyPath(),
                        summary.columnName(),
                        summary.dataType(),
                        summary.sensitiveLevel(),
                        summary.systemManaged(),
                        summary.status(),
                        summary.version()))
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(responses, traceId));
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

    public record ResourceFieldResponse(
            String id,
            String resourceId,
            String fieldCode,
            String propertyPath,
            String columnName,
            String dataType,
            String sensitiveLevel,
            boolean systemManaged,
            String status,
            @NumericLong long version) {
    }
}
