package cc.ivera.iam.authorization.interfaces.http;

import cc.ivera.iam.authorization.application.port.out.RolePermissionDataScopeRepository.DataScopeBindingInput;
import cc.ivera.iam.authorization.application.service.ReplaceRolePermissionDataScopesUseCase;
import cc.ivera.iam.authorization.application.service.ReplaceRolePermissionFieldPoliciesUseCase;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.authorization.interfaces.http.dto.DataScopeBinding;
import cc.ivera.iam.authorization.interfaces.http.dto.PermissionVersionResponse;
import cc.ivera.iam.authorization.interfaces.http.dto.ReplaceDataScopesRequest;
import cc.ivera.iam.authorization.interfaces.http.dto.ReplaceFieldPoliciesRequest;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/admin/v1/role-permissions")
@ConditionalOnProperty(prefix = "iam.authorization", name = "enabled", havingValue = "true")
public class RolePermissionBindingController {

    private final ReplaceRolePermissionDataScopesUseCase replaceDataScopesUseCase;
    private final ReplaceRolePermissionFieldPoliciesUseCase replaceFieldPoliciesUseCase;

    public RolePermissionBindingController(
            ReplaceRolePermissionDataScopesUseCase replaceDataScopesUseCase,
            ReplaceRolePermissionFieldPoliciesUseCase replaceFieldPoliciesUseCase) {
        this.replaceDataScopesUseCase = replaceDataScopesUseCase;
        this.replaceFieldPoliciesUseCase = replaceFieldPoliciesUseCase;
    }

    @PutMapping("/{rolePermissionId}/data-scopes")
    @RequirePermission(resource = "role-permission-binding", operation = "replace-data-scopes")
    public ResponseEntity<ApiResponse<PermissionVersionResponse>> replaceDataScopes(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long rolePermissionId,
            @Valid @RequestBody ReplaceDataScopesRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        List<DataScopeBindingInput> bindings = request.bindings().stream()
                .map(this::toInput)
                .toList();
        var result = replaceDataScopesUseCase.replace(
                tenantId, rolePermissionId, bindings, request.bindingVersion());
        var response = new PermissionVersionResponse(result.bindingVersion(), result.permissionVersion());
        return ResponseEntity.ok(ApiResponse.ok(response, traceId));
    }

    @PutMapping("/{rolePermissionId}/field-policies")
    @RequirePermission(resource = "role-permission-binding", operation = "replace-field-policies")
    public ResponseEntity<ApiResponse<PermissionVersionResponse>> replaceFieldPolicies(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long rolePermissionId,
            @Valid @RequestBody ReplaceFieldPoliciesRequest request,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        var result = replaceFieldPoliciesUseCase.replace(
                tenantId, rolePermissionId, request.fieldPolicyIds(), request.bindingVersion());
        var response = new PermissionVersionResponse(result.bindingVersion(), result.permissionVersion());
        return ResponseEntity.ok(ApiResponse.ok(response, traceId));
    }

    private DataScopeBindingInput toInput(DataScopeBinding binding) {
        return new DataScopeBindingInput(
                binding.dataScopeId(),
                binding.mergeMode(),
                binding.teamIds(),
                binding.includeChildren());
    }
}
