package cc.ivera.iam.audit.interfaces.rest;

import cc.ivera.iam.audit.application.model.AuditChainVerificationResult;
import cc.ivera.iam.audit.application.service.VerifyAuditChainUseCase;
import cc.ivera.iam.audit.interfaces.rest.dto.AuditChainVerificationResponse;
import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.observability.trace.TraceContextConstants;
import cc.ivera.iam.security.delegation.TrustedRequestContextResolver;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Re-verifies the per-tenant audit hash chain (spec §14.2.7). The tenant is
 * resolved exclusively from the trusted delegation context.
 */
@RestController
@RequestMapping
@ConditionalOnProperty(prefix = "iam.audit", name = "enabled", havingValue = "true")
public class AuditChainVerificationController {

    private static final int DEFAULT_LIMIT = 200;

    private final VerifyAuditChainUseCase verifyAuditChainUseCase;

    public AuditChainVerificationController(VerifyAuditChainUseCase verifyAuditChainUseCase) {
        this.verifyAuditChainUseCase = verifyAuditChainUseCase;
    }

    @GetMapping("/admin/v1/audit/chain-verification")
    @RequirePermission(resource = "audit", operation = "verify")
    public ResponseEntity<ApiResponse<AuditChainVerificationResponse>> verify(
            @RequestParam(value = "tenantId", required = false) Long queryTenantId,
            @RequestParam(value = "afterId", required = false) Long afterId,
            @RequestParam(value = "limit", required = false, defaultValue = "" + DEFAULT_LIMIT) int limit,
            HttpServletRequest httpRequest) {
        long tenantId = TrustedRequestContextResolver.resolveTenantId(httpRequest, queryTenantId);
        AuditChainVerificationResult result = verifyAuditChainUseCase.verify(
                tenantId,
                afterId == null ? 0L : afterId,
                limit);
        var response = new AuditChainVerificationResponse(
                tenantId,
                result.verifiedCount(),
                result.firstBrokenLogId(),
                result.consistent());
        return ResponseEntity.ok(ApiResponse.ok(response, TraceContextConstants.currentTraceId()));
    }
}
