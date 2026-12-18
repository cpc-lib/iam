package cc.ivera.iam.authorization.interfaces.http;

import cc.ivera.iam.authorization.application.service.BumpTenantPermissionVersionUseCase;
import cc.ivera.iam.authorization.application.service.RegisterPermissionCatalogUseCase;
import cc.ivera.iam.authorization.application.service.ResolveEffectivePoliciesUseCase;
import cc.ivera.iam.authorization.application.service.SyncTenantEntitlementPermissionsUseCase;
import cc.ivera.iam.authorization.domain.model.DataPredicateArtifact;
import cc.ivera.iam.authorization.domain.model.FieldReadPlanArtifact;
import cc.ivera.iam.authorization.domain.model.FieldWritePlanArtifact;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.authorization.interfaces.http.dto.DataPredicateArtifactResponse;
import cc.ivera.iam.authorization.interfaces.http.dto.EffectivePolicyRequest;
import cc.ivera.iam.authorization.interfaces.http.dto.FieldReadPlanArtifactResponse;
import cc.ivera.iam.authorization.interfaces.http.dto.FieldWritePlanArtifactResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@RestController
@RequestMapping("/internal/v1/authorization")
@ConditionalOnProperty(prefix = "iam.authorization", name = "enabled", havingValue = "true")
public class AuthorizationPolicyController {

    private final ResolveEffectivePoliciesUseCase resolveEffectivePoliciesUseCase;
    private final BumpTenantPermissionVersionUseCase bumpTenantPermissionVersionUseCase;
    private final SyncTenantEntitlementPermissionsUseCase syncTenantEntitlementPermissionsUseCase;
    private final RegisterPermissionCatalogUseCase registerPermissionCatalogUseCase;

    public AuthorizationPolicyController(ResolveEffectivePoliciesUseCase resolveEffectivePoliciesUseCase) {
        this(resolveEffectivePoliciesUseCase, null, null, null);
    }

    public AuthorizationPolicyController(
            ResolveEffectivePoliciesUseCase resolveEffectivePoliciesUseCase,
            BumpTenantPermissionVersionUseCase bumpTenantPermissionVersionUseCase) {
        this(resolveEffectivePoliciesUseCase, bumpTenantPermissionVersionUseCase, null, null);
    }

    public AuthorizationPolicyController(
            ResolveEffectivePoliciesUseCase resolveEffectivePoliciesUseCase,
            BumpTenantPermissionVersionUseCase bumpTenantPermissionVersionUseCase,
            SyncTenantEntitlementPermissionsUseCase syncTenantEntitlementPermissionsUseCase) {
        this(resolveEffectivePoliciesUseCase, bumpTenantPermissionVersionUseCase, syncTenantEntitlementPermissionsUseCase, null);
    }

    @Autowired
    public AuthorizationPolicyController(
            ResolveEffectivePoliciesUseCase resolveEffectivePoliciesUseCase,
            BumpTenantPermissionVersionUseCase bumpTenantPermissionVersionUseCase,
            SyncTenantEntitlementPermissionsUseCase syncTenantEntitlementPermissionsUseCase,
            RegisterPermissionCatalogUseCase registerPermissionCatalogUseCase) {
        this.resolveEffectivePoliciesUseCase = resolveEffectivePoliciesUseCase;
        this.bumpTenantPermissionVersionUseCase = bumpTenantPermissionVersionUseCase;
        this.syncTenantEntitlementPermissionsUseCase = syncTenantEntitlementPermissionsUseCase;
        this.registerPermissionCatalogUseCase = registerPermissionCatalogUseCase;
    }

    /**
     * DEF-174: called by iam-identity-service after role deletion/disable so cached
     * authorization decisions referencing the removed role are invalidated via the tenant
     * permission version bump.
     */
    @PostMapping("/tenants/{tenantId}/permission-version-bump")
    public ResponseEntity<ApiResponse<Map<String, Object>>> bumpTenantPermissionVersion(
            @PathVariable long tenantId,
            @Valid @RequestBody PermissionVersionBumpRequest request) {
        String traceId = UUID.randomUUID().toString();
        if (bumpTenantPermissionVersionUseCase == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new ApiResponse<>(false, "IAM_AUTHZ_VERSION_BUMP_UNAVAILABLE", null, traceId));
        }
        long newVersion = bumpTenantPermissionVersionUseCase.bump(tenantId, request.reason());
        return ResponseEntity.ok(ApiResponse.ok(
                Map.of(
                        "tenantId", String.valueOf(tenantId),
                        "permissionVersion", newVersion),
                traceId));
    }

    /**
     * SPEC 48 Phase 2: called by iam-identity-service when platform super admin revokes
     * menus from a tenant so revoked menu-linked API permissions are pruned across all tenant roles.
     */
    @PostMapping("/tenants/{tenantId}/sync-entitlement")
    public ResponseEntity<ApiResponse<Map<String, Object>>> syncTenantEntitlement(
            @PathVariable long tenantId,
            @Valid @RequestBody SyncTenantEntitlementRequest request) {
        String traceId = UUID.randomUUID().toString();
        if (syncTenantEntitlementPermissionsUseCase == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new ApiResponse<>(false, "IAM_AUTHZ_ENTITLEMENT_SYNC_UNAVAILABLE", null, traceId));
        }
        int prunedCount = syncTenantEntitlementPermissionsUseCase.pruneRevokedPermissions(
                tenantId, request.revokedPermissionCodes(), request.reason());
        return ResponseEntity.ok(ApiResponse.ok(
                Map.of(
                        "tenantId", String.valueOf(tenantId),
                        "prunedPermissionCount", prunedCount),
                traceId));
    }

    /**
     * DEF-176 ①: Declarative permission catalog self-registration endpoint.
     */
    @PostMapping("/tenants/{tenantId}/catalog/register")
    public ResponseEntity<ApiResponse<Map<String, Object>>> registerPermissionCatalog(
            @PathVariable long tenantId,
            @Valid @RequestBody RegisterCatalogRequest request) {
        String traceId = UUID.randomUUID().toString();
        if (registerPermissionCatalogUseCase == null) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(new ApiResponse<>(false, "IAM_AUTHZ_CATALOG_REGISTER_UNAVAILABLE", null, traceId));
        }
        int registeredCount = registerPermissionCatalogUseCase.register(tenantId, request.resourceOperations());
        return ResponseEntity.ok(ApiResponse.ok(
                Map.of(
                        "tenantId", String.valueOf(tenantId),
                        "registeredPermissionCount", registeredCount),
                traceId));
    }

    @PostMapping("/effective-policies")
    public ResponseEntity<ApiResponse<ResolveEffectivePoliciesUseCase.Result>> resolveEffectivePolicies(
            @Valid @RequestBody EffectivePolicyRequest request) {
        String traceId = UUID.randomUUID().toString();
        var result = resolveEffectivePoliciesUseCase.resolve(
                request.tenantId(), request.subjectId(), request.resourceId(),
                request.operationId(), request.permissionVersion(), request.requestId());
        return ResponseEntity.ok(ApiResponse.ok(result, traceId));
    }

    @GetMapping("/data-predicates/{ref}")
    public ResponseEntity<ApiResponse<DataPredicateArtifactResponse>> getDataPredicate(
            @PathVariable String ref) {
        String traceId = UUID.randomUUID().toString();
        Optional<DataPredicateArtifact> artifact = resolveEffectivePoliciesUseCase.resolveDataPredicate(ref);
        return artifact
                .map(a -> ResponseEntity.ok(
                        ApiResponse.ok(DataPredicateArtifactResponse.fromArtifact(a), traceId)))
                .orElseGet(() -> notFound("IAM_AUTHZ_DATA_PREDICATE_NOT_FOUND", traceId));
    }

    @GetMapping("/field-read-plans/{ref}")
    public ResponseEntity<ApiResponse<FieldReadPlanArtifactResponse>> getFieldReadPlan(
            @PathVariable String ref) {
        String traceId = UUID.randomUUID().toString();
        Optional<FieldReadPlanArtifact> artifact = resolveEffectivePoliciesUseCase.resolveFieldReadPlan(ref);
        return artifact
                .map(a -> ResponseEntity.ok(
                        ApiResponse.ok(FieldReadPlanArtifactResponse.fromArtifact(a), traceId)))
                .orElseGet(() -> notFound("IAM_AUTHZ_FIELD_READ_PLAN_NOT_FOUND", traceId));
    }

    @GetMapping("/field-write-plans/{ref}")
    public ResponseEntity<ApiResponse<FieldWritePlanArtifactResponse>> getFieldWritePlan(
            @PathVariable String ref) {
        String traceId = UUID.randomUUID().toString();
        Optional<FieldWritePlanArtifact> artifact = resolveEffectivePoliciesUseCase.resolveFieldWritePlan(ref);
        return artifact
                .map(a -> ResponseEntity.ok(
                        ApiResponse.ok(FieldWritePlanArtifactResponse.fromArtifact(a), traceId)))
                .orElseGet(() -> notFound("IAM_AUTHZ_FIELD_WRITE_PLAN_NOT_FOUND", traceId));
    }

    private static <T> ResponseEntity<ApiResponse<T>> notFound(String code, String traceId) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ApiResponse<>(false, code, null, traceId));
    }

    public record PermissionVersionBumpRequest(@jakarta.validation.constraints.NotBlank String reason) {
    }

    public record SyncTenantEntitlementRequest(
            List<String> revokedPermissionCodes,
            String reason) {
    }

    public record RegisterCatalogRequest(Map<String, List<String>> resourceOperations) {
    }
}
