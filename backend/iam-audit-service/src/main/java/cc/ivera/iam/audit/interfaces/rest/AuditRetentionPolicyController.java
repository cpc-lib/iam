package cc.ivera.iam.audit.interfaces.rest;

import cc.ivera.iam.audit.application.service.GetAuditRetentionPolicyUseCase;
import cc.ivera.iam.audit.application.service.UpdateAuditRetentionPolicyUseCase;
import cc.ivera.iam.audit.domain.model.AuditRetentionPolicy;
import cc.ivera.iam.audit.interfaces.rest.dto.AuditRetentionPolicyResponse;
import cc.ivera.iam.audit.interfaces.rest.dto.UpdateAuditRetentionPolicyRequest;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.observability.trace.TraceContextConstants;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Per-tenant audit retention policy administration (spec §14.2.7). Tenant and
 * operator are resolved exclusively from the trusted delegation context.
 */
@RestController
@RequestMapping
@ConditionalOnProperty(prefix = "iam.audit", name = "enabled", havingValue = "true")
public class AuditRetentionPolicyController {

    private final GetAuditRetentionPolicyUseCase getAuditRetentionPolicyUseCase;
    private final UpdateAuditRetentionPolicyUseCase updateAuditRetentionPolicyUseCase;

    public AuditRetentionPolicyController(
            GetAuditRetentionPolicyUseCase getAuditRetentionPolicyUseCase,
            UpdateAuditRetentionPolicyUseCase updateAuditRetentionPolicyUseCase) {
        this.getAuditRetentionPolicyUseCase = getAuditRetentionPolicyUseCase;
        this.updateAuditRetentionPolicyUseCase = updateAuditRetentionPolicyUseCase;
    }

    @GetMapping("/admin/v1/audit/retention-policy")
    @RequirePermission(resource = "audit", operation = "retention-read")
    public ResponseEntity<ApiResponse<AuditRetentionPolicyResponse>> get(
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, queryTenantId);
        AuditRetentionPolicy policy = getAuditRetentionPolicyUseCase.get(tenantId);
        return ResponseEntity.ok(ApiResponse.ok(
                AuditRetentionPolicyResponse.from(policy), TraceContextConstants.currentTraceId()));
    }

    @PutMapping("/admin/v1/audit/retention-policy")
    @RequirePermission(resource = "audit", operation = "retention-update")
    public ResponseEntity<ApiResponse<AuditRetentionPolicyResponse>> update(
            @Valid @RequestBody UpdateAuditRetentionPolicyRequest request,
            @RequestHeader(value = "X-Tenant-Id", required = false) Long headerTenantId,
            @RequestHeader(value = "X-User-Id", required = false) Long headerUserId,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, headerTenantId);
        long operatorId = TrustedRequestContextResolver.resolveSubjectId(httpRequest, headerUserId);
        AuditRetentionPolicy policy = updateAuditRetentionPolicyUseCase.update(
                tenantId, request.retentionDays(), operatorId);
        return ResponseEntity.ok(ApiResponse.ok(
                AuditRetentionPolicyResponse.from(policy), TraceContextConstants.currentTraceId()));
    }
}
