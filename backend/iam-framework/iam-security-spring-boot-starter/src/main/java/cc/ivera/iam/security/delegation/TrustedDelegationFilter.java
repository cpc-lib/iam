package cc.ivera.iam.security.delegation;

import cc.ivera.iam.common.security.delegation.DelegationTokenDecoder;
import cc.ivera.iam.common.security.delegation.DelegationValidationFailure;
import cc.ivera.iam.common.security.delegation.DelegationValidationResult;
import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Objects;

/** Servlet request fence that publishes context only after full token validation. */
public final class TrustedDelegationFilter extends OncePerRequestFilter {

    public static final String DELEGATION_HEADER = "X-IAM-Delegation";
    public static final String TRUSTED_CONTEXT_ATTRIBUTE = TrustedRequestContext.class.getName();
    public static final String UNTRUSTED_CONTEXT_ALLOWED_ATTRIBUTE =
            TrustedDelegationFilter.class.getName() + ".UNTRUSTED_CONTEXT_ALLOWED";

    private final DelegationTokenDecoder decoder;
    private final RequestMatcher protectedRequestMatcher;
    private final RequestTraceIdResolver traceIdResolver;
    private final boolean untrustedFallback;

    public TrustedDelegationFilter(
            DelegationTokenDecoder decoder,
            RequestMatcher protectedRequestMatcher,
            RequestTraceIdResolver traceIdResolver) {
        this(decoder, protectedRequestMatcher, traceIdResolver, false);
    }

    public TrustedDelegationFilter(
            RequestMatcher protectedRequestMatcher,
            RequestTraceIdResolver traceIdResolver,
            boolean allowUntrustedTenantHeader) {
        this(null, protectedRequestMatcher, traceIdResolver, allowUntrustedTenantHeader);
    }

    private TrustedDelegationFilter(
            DelegationTokenDecoder decoder,
            RequestMatcher protectedRequestMatcher,
            RequestTraceIdResolver traceIdResolver,
            boolean untrustedFallback) {
        this.decoder = decoder;
        this.protectedRequestMatcher = Objects.requireNonNull(
                protectedRequestMatcher, "protectedRequestMatcher must not be null");
        this.traceIdResolver = Objects.requireNonNull(traceIdResolver, "traceIdResolver must not be null");
        this.untrustedFallback = untrustedFallback;
        if (decoder == null && !untrustedFallback) {
            org.slf4j.LoggerFactory.getLogger(TrustedDelegationFilter.class).warn(
                    "Delegation authentication is disabled; protected requests will be rejected with 401");
        }
        if (untrustedFallback) {
            org.slf4j.LoggerFactory.getLogger(TrustedDelegationFilter.class).warn(
                    "SECURITY WARNING: trusting untrusted tenant/user headers because "
                            + "iam.security.delegation.allow-untrusted-tenant-header=true; never enable in production");
        }
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (Boolean.TRUE.equals(request.getAttribute(InternalServiceTokenFilter.AUTHENTICATED_ATTRIBUTE))) {
            return true;
        }
        return !untrustedFallback && !protectedRequestMatcher.matches(request);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        if (decoder == null) {
            if (untrustedFallback) {
                request.setAttribute(UNTRUSTED_CONTEXT_ALLOWED_ATTRIBUTE, Boolean.TRUE);
                filterChain.doFilter(request, response);
            } else {
                reject(
                        request,
                        response,
                        HttpServletResponse.SC_UNAUTHORIZED,
                        "IAM_AUTHENTICATION_REQUIRED",
                        "Authentication required");
            }
            return;
        }
        DelegationValidationResult result = decoder.decode(request.getHeader(DELEGATION_HEADER));
        if (!result.isValid()) {
            if (result.failure() == DelegationValidationFailure.KEY_RESOLUTION_UNAVAILABLE) {
                reject(
                        request,
                        response,
                        HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                        "IAM_AUTHENTICATION_DEPENDENCY_UNAVAILABLE",
                        "Authentication temporarily unavailable");
            } else {
                reject(
                        request,
                        response,
                        HttpServletResponse.SC_UNAUTHORIZED,
                        "IAM_AUTHENTICATION_REQUIRED",
                        "Authentication required");
            }
            return;
        }
        TrustedRequestContext trusted = result.trustedContext().orElseThrow();
        if (hasConflictingLong(request.getHeader("X-Tenant-Id"), trusted.tenantId())
                || hasConflictingLong(request.getParameter("tenantId"), trusted.tenantId())) {
            reject(
                    request,
                    response,
                    HttpServletResponse.SC_FORBIDDEN,
                    "IAM_TENANT_CONTEXT_MISMATCH",
                    "Client tenantId does not match verified delegation context");
            return;
        }
        if (hasConflictingLong(request.getHeader("X-User-Id"), trusted.subjectId())
                || hasConflictingLong(request.getHeader("X-Operator-User-Id"), trusted.subjectId())
                || hasConflictingLong(request.getHeader("X-Actor-User-Id"), trusted.subjectId())) {
            reject(
                    request,
                    response,
                    HttpServletResponse.SC_FORBIDDEN,
                    "IAM_SUBJECT_CONTEXT_MISMATCH",
                    "Client user identity header does not match verified delegation context");
            return;
        }
        if (hasConflictingLong(request.getHeader("X-Session-Id"), trusted.sessionId())) {
            reject(
                    request,
                    response,
                    HttpServletResponse.SC_FORBIDDEN,
                    "IAM_SESSION_CONTEXT_MISMATCH",
                    "Client session header does not match verified delegation context");
            return;
        }
        request.setAttribute(TRUSTED_CONTEXT_ATTRIBUTE, trusted);
        org.slf4j.MDC.put("tenantId", String.valueOf(trusted.tenantId()));
        org.slf4j.MDC.put("userId", String.valueOf(trusted.subjectId()));
        filterChain.doFilter(request, response);
    }

    private static boolean hasConflictingLong(String rawValue, long expected) {
        if (rawValue == null || rawValue.isBlank()) {
            return false;
        }
        try {
            return Long.parseUnsignedLong(rawValue.trim()) != expected;
        } catch (NumberFormatException ex) {
            return true;
        }
    }

    private void reject(
            HttpServletRequest request,
            HttpServletResponse response,
            int status,
            String code,
            String message) throws IOException {
        String traceId = normalizeTraceId(traceIdResolver.resolve(request));
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.getWriter().write(
                "{\"success\":false,\"code\":\""
                        + code
                        + "\",\"message\":\""
                        + message
                        + "\",\"traceId\":\""
                        + traceId
                        + "\"}");
    }

    private static String normalizeTraceId(String value) {
        if (value == null || !value.matches("[A-Za-z0-9._:-]{8,128}")) {
            return "trace-unavailable";
        }
        return value;
    }
}
