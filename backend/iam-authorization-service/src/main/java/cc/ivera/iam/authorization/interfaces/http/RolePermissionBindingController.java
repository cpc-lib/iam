package cc.ivera.iam.authorization.interfaces.http;

import cc.ivera.iam.authorization.application.port.out.ResolvedDataScopeRepository;
import cc.ivera.iam.authorization.application.port.out.ResolvedFieldPolicyRepository;
import cc.ivera.iam.authorization.application.port.out.RolePermissionDataScopeRepository.DataScopeBindingInput;
import cc.ivera.iam.authorization.application.service.ReplaceRolePermissionDataScopesUseCase;
import cc.ivera.iam.authorization.application.service.ReplaceRolePermissionFieldPoliciesUseCase;
import cc.ivera.iam.authorization.domain.model.ResolvedDataScope;
import cc.ivera.iam.authorization.domain.model.ResolvedFieldPolicy;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.authorization.interfaces.http.dto.DataScopeBinding;
import cc.ivera.iam.authorization.interfaces.http.dto.PermissionVersionResponse;
import cc.ivera.iam.authorization.interfaces.http.dto.ReplaceDataScopesRequest;
import cc.ivera.iam.authorization.interfaces.http.dto.ReplaceFieldPoliciesRequest;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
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
@RequestMapping("/admin/v1/role-permissions")
@ConditionalOnProperty(prefix = "iam.authorization", name = "enabled", havingValue = "true")
public class RolePermissionBindingController {

    private final ReplaceRolePermissionDataScopesUseCase replaceDataScopesUseCase;
    private final ReplaceRolePermissionFieldPoliciesUseCase replaceFieldPoliciesUseCase;
    private final ResolvedDataScopeRepository resolvedDataScopeRepository;
    private final ResolvedFieldPolicyRepository resolvedFieldPolicyRepository;

    @Autowired
    public RolePermissionBindingController(
            ReplaceRolePermissionDataScopesUseCase replaceDataScopesUseCase,
            ReplaceRolePermissionFieldPoliciesUseCase replaceFieldPoliciesUseCase,
            ResolvedDataScopeRepository resolvedDataScopeRepository,
            ResolvedFieldPolicyRepository resolvedFieldPolicyRepository) {
        this.replaceDataScopesUseCase = replaceDataScopesUseCase;
        this.replaceFieldPoliciesUseCase = replaceFieldPoliciesUseCase;
        this.resolvedDataScopeRepository = resolvedDataScopeRepository;
        this.resolvedFieldPolicyRepository = resolvedFieldPolicyRepository;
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

    /** DEF-178: read the data scopes currently bound to a role-permission grant. */
    @GetMapping("/{rolePermissionId}/data-scopes")
    @RequirePermission(resource = "role-permission", operation = "read")
    public ResponseEntity<ApiResponse<List<BoundDataScopeResponse>>> listDataScopes(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long rolePermissionId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        List<BoundDataScopeResponse> responses = resolvedDataScopeRepository
                .findForRolePermissions(tenantId, List.of(rolePermissionId)).stream()
                .map(RolePermissionBindingController::toBoundDataScopeResponse)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(responses, traceId));
    }

    /** DEF-178: read the field policies currently bound to a role-permission grant. */
    @GetMapping("/{rolePermissionId}/field-policies")
    @RequirePermission(resource = "role-permission", operation = "read")
    public ResponseEntity<ApiResponse<List<BoundFieldPolicyResponse>>> listFieldPolicies(
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @PathVariable long rolePermissionId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        String traceId = UUID.randomUUID().toString();
        List<BoundFieldPolicyResponse> responses = resolvedFieldPolicyRepository
                .findForRolePermissions(tenantId, List.of(rolePermissionId)).stream()
                .map(RolePermissionBindingController::toBoundFieldPolicyResponse)
                .toList();
        return ResponseEntity.ok(ApiResponse.ok(responses, traceId));
    }

    private static BoundDataScopeResponse toBoundDataScopeResponse(ResolvedDataScope scope) {
        return new BoundDataScopeResponse(
                String.valueOf(scope.rolePermissionId()),
                String.valueOf(scope.dataScopeId()),
                scope.scopeCode(),
                scope.scopeType(),
                scope.customPolicyId() == null ? null : String.valueOf(scope.customPolicyId()),
                scope.mergeMode(),
                scope.teamIds().stream().map(String::valueOf).toList());
    }

    private static BoundFieldPolicyResponse toBoundFieldPolicyResponse(ResolvedFieldPolicy policy) {
        return new BoundFieldPolicyResponse(
                String.valueOf(policy.rolePermissionId()),
                String.valueOf(policy.fieldId()),
                policy.readable(),
                policy.writable(),
                policy.hidden(),
                policy.maskStrategyId() == null ? null : String.valueOf(policy.maskStrategyId()),
                policy.priority());
    }

    public record BoundDataScopeResponse(
            String rolePermissionId,
            String dataScopeId,
            String scopeCode,
            String scopeType,
            String customPolicyId,
            String mergeMode,
            List<String> teamIds) {
    }

    public record BoundFieldPolicyResponse(
            String rolePermissionId,
            String fieldId,
            boolean readable,
            boolean writable,
            boolean hidden,
            String maskStrategyId,
            int priority) {
    }
}
