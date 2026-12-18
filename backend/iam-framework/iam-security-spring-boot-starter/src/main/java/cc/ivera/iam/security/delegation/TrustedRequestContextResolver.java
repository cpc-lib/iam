package cc.ivera.iam.security.delegation;

import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import jakarta.servlet.http.HttpServletRequest;

import java.util.Optional;

/**
 * Resolves tenant and subject identifiers from the gateway-signed {@link TrustedRequestContext}
 * whenever delegation authentication is active, rejecting client-supplied mismatches to prevent
 * cross-tenant or cross-user IDOR spoofing (DEF-002).
 */
public final class TrustedRequestContextResolver {

    private TrustedRequestContextResolver() {
    }

    public static Optional<TrustedRequestContext> current(HttpServletRequest request) {
        if (request == null) {
            return Optional.empty();
        }
        Object attr = request.getAttribute(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE);
        if (attr instanceof TrustedRequestContext ctx) {
            return Optional.of(ctx);
        }
        return Optional.empty();
    }

    /**
     * When a verified {@link TrustedRequestContext} is present, enforces its {@code tenantId}
     * and rejects any conflicting client-supplied value. Untrusted values are accepted only when
     * the explicitly enabled local-development fallback filter marked this request.
     */
    public static long resolveTenantId(HttpServletRequest request, Long clientTenantId) {
        Optional<TrustedRequestContext> trusted = current(request);
        if (trusted.isPresent()) {
            long trustedTenantId = trusted.get().tenantId();
            if (clientTenantId != null && clientTenantId != trustedTenantId) {
                throw new TrustedContextViolationException(
                        "IAM_TENANT_CONTEXT_MISMATCH",
                        "Client tenantId does not match verified delegation context");
            }
            return trustedTenantId;
        }
        requireExplicitUntrustedFallback(request);
        if (clientTenantId == null || clientTenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        return clientTenantId;
    }

    /**
     * 可缺省的租户解析：存在已验证委托上下文时校验并返回其 {@code tenantId}，
     * 否则原样返回客户端值（允许为 {@code null}）。
     *
     * <p>仅用于"允许无租户上下文"的平台级入口（如集群级任务调度开关）；
     * 普通业务端点必须使用 {@link #resolveTenantId} 以保证租户必填且 Fail-Closed。</p>
     */
    public static Long resolveOptionalTenantId(HttpServletRequest request, Long clientTenantId) {
        Optional<TrustedRequestContext> trusted = current(request);
        if (trusted.isPresent()) {
            long trustedTenantId = trusted.get().tenantId();
            if (clientTenantId != null && clientTenantId != trustedTenantId) {
                throw new TrustedContextViolationException(
                        "IAM_TENANT_CONTEXT_MISMATCH",
                        "Client tenantId does not match verified delegation context");
            }
            return trustedTenantId;
        }
        requireExplicitUntrustedFallback(request);
        return clientTenantId;
    }

    /**
     * When a verified {@link TrustedRequestContext} is present, enforces its {@code subjectId}
     * and rejects any conflicting client-supplied actor/operator userId.
     */
    public static long resolveSubjectId(HttpServletRequest request, Long clientSubjectId) {
        Optional<TrustedRequestContext> trusted = current(request);
        if (trusted.isPresent()) {
            long trustedSubjectId = trusted.get().subjectId();
            if (clientSubjectId != null && clientSubjectId != trustedSubjectId) {
                throw new TrustedContextViolationException(
                        "IAM_SUBJECT_CONTEXT_MISMATCH",
                        "Client operator/user id does not match verified delegation context");
            }
            return trustedSubjectId;
        }
        requireExplicitUntrustedFallback(request);
        if (clientSubjectId == null || clientSubjectId <= 0) {
            throw new IllegalArgumentException("userId must be positive");
        }
        return clientSubjectId;
    }

    /**
     * When a verified {@link TrustedRequestContext} is present, enforces its {@code sessionId}
     * and rejects any conflicting client-supplied session header/parameter (DEF-070).
     */
    public static long resolveSessionId(HttpServletRequest request, Long clientSessionId) {
        Optional<TrustedRequestContext> trusted = current(request);
        if (trusted.isPresent()) {
            long trustedSessionId = trusted.get().sessionId();
            if (clientSessionId != null && clientSessionId != trustedSessionId) {
                throw new TrustedContextViolationException(
                        "IAM_SESSION_CONTEXT_MISMATCH",
                        "Client sessionId does not match verified delegation context");
            }
            return trustedSessionId;
        }
        requireExplicitUntrustedFallback(request);
        if (clientSessionId == null || clientSessionId <= 0) {
            throw new IllegalArgumentException("sessionId must be positive");
        }
        return clientSessionId;
    }

    private static void requireExplicitUntrustedFallback(HttpServletRequest request) {
        if (request == null || !Boolean.TRUE.equals(request.getAttribute(
                TrustedDelegationFilter.UNTRUSTED_CONTEXT_ALLOWED_ATTRIBUTE))) {
            throw new TrustedContextViolationException(
                    "IAM_AUTHENTICATION_REQUIRED",
                    "Verified delegation context is required");
        }
    }
}
