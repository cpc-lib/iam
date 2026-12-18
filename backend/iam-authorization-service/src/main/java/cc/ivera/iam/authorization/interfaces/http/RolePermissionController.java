package cc.ivera.iam.authorization.interfaces.http;

import cc.ivera.iam.authorization.application.port.out.RolePermissionRepository;
import cc.ivera.iam.authorization.application.service.PermissionCatalogUseCase;
import cc.ivera.iam.authorization.application.service.ReplaceRolePermissionsUseCase;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.observability.trace.TraceContextConstants;
import cc.ivera.iam.security.delegation.TrustedContextViolationException;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/admin/v1/roles")
@ConditionalOnProperty(prefix = "iam.authorization", name = "enabled", havingValue = "true")
public class RolePermissionController {

    private final ReplaceRolePermissionsUseCase replaceRolePermissionsUseCase;
    private final PermissionCatalogUseCase permissionCatalogUseCase;

    public RolePermissionController(ReplaceRolePermissionsUseCase replaceRolePermissionsUseCase) {
        this(replaceRolePermissionsUseCase, null);
    }

    @Autowired
    public RolePermissionController(
            ReplaceRolePermissionsUseCase replaceRolePermissionsUseCase,
            PermissionCatalogUseCase permissionCatalogUseCase) {
        this.replaceRolePermissionsUseCase = replaceRolePermissionsUseCase;
        this.permissionCatalogUseCase = permissionCatalogUseCase;
    }

    @PutMapping("/{roleId}/permissions")
    @RequirePermission(resource = "role-permission", operation = "replace")
    public ResponseEntity<ApiResponse<ReplaceRolePermissionsUseCase.Result>> replacePermissions(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            @PathVariable long roleId,
            @Valid @RequestBody ReplacePermissionsRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        Long callerUserId = resolveCallerUserId(httpRequest, headerUserId);
        String traceId = UUID.randomUUID().toString();
        var result = replaceRolePermissionsUseCase.replace(
                tenantId, roleId, request.permissionIds(), request.roleVersion(), callerUserId);
        return ResponseEntity.ok(ApiResponse.ok(result, traceId));
    }

    /** DEF-174: read-only permission catalog so administrators can see what can be bound. */
    @GetMapping("/permissions/catalog")
    @RequirePermission(resource = "role-permission", operation = "read")
    public ResponseEntity<ApiResponse<List<PermissionCatalogEntryResponse>>> permissionCatalog(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        List<PermissionCatalogEntryResponse> entries = permissionCatalogUseCase.catalog(tenantId).stream()
                .map(PermissionCatalogEntryResponse::fromEntry)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(entries, traceId));
    }

    /** DEF-174: read-only view of the permissions currently bound to a role. */
    @GetMapping("/{roleId}/permissions")
    @RequirePermission(resource = "role-permission", operation = "read")
    public ResponseEntity<ApiResponse<List<PermissionCatalogEntryResponse>>> rolePermissions(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long roleId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        List<PermissionCatalogEntryResponse> entries =
                permissionCatalogUseCase.rolePermissions(tenantId, roleId).stream()
                        .map(PermissionCatalogEntryResponse::fromEntry)
                        .toList();
        return ResponseEntity.ok(ApiResponse.ok(entries, traceId));
    }

    public record ReplacePermissionsRequest(
            @NotNull Long roleVersion,
            @NotNull List<Long> permissionIds) {
    }

    private static Long resolveCallerUserId(HttpServletRequest httpRequest, Long headerUserId) {
        if (TrustedRequestContextResolver.current(httpRequest).isPresent()) {
            return TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        }
        return headerUserId;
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

    public record PermissionCatalogEntryResponse(
            String permissionId,
            String resourceCode,
            String resourceName,
            String operationCode,
            String operationName) {

        static PermissionCatalogEntryResponse fromEntry(RolePermissionRepository.CatalogEntry entry) {
            return new PermissionCatalogEntryResponse(
                    String.valueOf(entry.permissionId()),
                    entry.resourceCode(),
                    entry.resourceName(),
                    entry.operationCode(),
                    entry.operationName());
        }
    }
}
