package com.enterprise.iam.security.delegation;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Objects;

/**
 * Fail-Closed constant-time service-token authentication filter for {@code /internal/**} endpoints (DEF-019).
 */
public final class InternalServiceTokenFilter extends OncePerRequestFilter {

    private final byte[] expectedSecretBytes;
    private final String headerName;
    private final RequestMatcher protectedRequestMatcher;
    private final RequestTraceIdResolver traceIdResolver;

    public InternalServiceTokenFilter(
            String expectedSecret,
            String headerName,
            RequestMatcher protectedRequestMatcher,
            RequestTraceIdResolver traceIdResolver) {
        if (expectedSecret == null || expectedSecret.trim().length() < 16) {
            throw new IllegalArgumentException("expectedSecret must be at least 16 characters");
        }
        this.expectedSecretBytes = expectedSecret.trim().getBytes(StandardCharsets.UTF_8);
        this.headerName = (headerName == null || headerName.isBlank()) ? "X-IAM-Internal-Token" : headerName.trim();
        this.protectedRequestMatcher = Objects.requireNonNull(protectedRequestMatcher, "protectedRequestMatcher must not be null");
        this.traceIdResolver = Objects.requireNonNull(traceIdResolver, "traceIdResolver must not be null");
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !protectedRequestMatcher.matches(request);
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String presented = request.getHeader(headerName);
        if (presented == null || presented.isBlank()
                || !MessageDigest.isEqual(expectedSecretBytes, presented.trim().getBytes(StandardCharsets.UTF_8))) {
            String traceId = normalizeTraceId(traceIdResolver.resolve(request));
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setCharacterEncoding("UTF-8");
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            response.getWriter().write(
                    "{\"success\":false,\"code\":\"IAM_INTERNAL_AUTH_REQUIRED\","
                            + "\"message\":\"Internal service authentication required\",\"traceId\":\""
                            + traceId + "\"}");
            return;
        }
        filterChain.doFilter(request, response);
    }

    private static String normalizeTraceId(String value) {
        if (value == null || !value.matches("[A-Za-z0-9._:-]{8,128}")) {
            return "trace-unavailable";
        }
        return value;
    }
}
