package cc.ivera.iam.identity.interfaces.http;

import cc.ivera.iam.common.web.ApiResponse;
import cc.ivera.iam.identity.application.service.ManageTenantGovernanceConfigUseCase;
import cc.ivera.iam.observability.trace.TraceContextConstants;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Objects;

/**
 * DEF-189: Internal service-to-service endpoint exposing per-tenant security policy & quotas
 * for runtime enforcement by {@code iam-auth-service}, {@code iam-gateway}, and {@code iam-file-service}.
 * Protected by {@code InternalServiceTokenFilter} under {@code /internal/v1/**}.
 */
@RestController
@RequestMapping("/internal/v1/tenants")
@ConditionalOnBean(ManageTenantGovernanceConfigUseCase.class)
public class InternalTenantPolicyController {

    private final ManageTenantGovernanceConfigUseCase governanceConfigUseCase;

    public InternalTenantPolicyController(ManageTenantGovernanceConfigUseCase governanceConfigUseCase) {
        this.governanceConfigUseCase = Objects.requireNonNull(governanceConfigUseCase);
    }

    @GetMapping("/{tenantId}/security-policy")
    public ResponseEntity<ApiResponse<InternalTenantPolicyResponse>> getSecurityPolicy(
            @PathVariable long tenantId) {
        var config = governanceConfigUseCase.get(tenantId);
        var p = config.policy();
        var q = config.quota();
        List<String> cidrs = (p.allowedIpCidrs() == null || p.allowedIpCidrs().isBlank())
                ? List.of()
                : java.util.Arrays.stream(p.allowedIpCidrs().split(","))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .toList();
        return ResponseEntity.ok(ApiResponse.ok(
                new InternalTenantPolicyResponse(
                        String.valueOf(tenantId),
                        p.minPasswordLength(),
                        p.requirePasswordComplexity(),
                        p.maxLoginFailures(),
                        p.lockoutMinutes(),
                        p.sessionTtlMinutes(),
                        p.mfaRequired(),
                        cidrs,
                        q.maxStorageBytes(),
                        q.rateLimitRps()),
                TraceContextConstants.currentTraceId()));
    }

    public record InternalTenantPolicyResponse(
            String tenantId,
            int minPasswordLength,
            boolean requirePasswordComplexity,
            int maxLoginFailures,
            int lockoutMinutes,
            int sessionTtlMinutes,
            boolean mfaRequired,
            List<String> allowedIpCidrs,
            long maxStorageBytes,
            int rateLimitRps) {
    }
}
