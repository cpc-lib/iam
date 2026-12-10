package com.enterprise.iam.security.delegation;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.server.PathContainer;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

import java.util.List;
import java.util.Objects;

/** Matches explicitly configured service paths without permitting broad public-API patterns. */
public final class PathPatternDelegationRequestMatcher implements RequestMatcher {

    private final List<PathPattern> patterns;
    private final List<PathPattern> excludedPatterns;

    public PathPatternDelegationRequestMatcher(List<String> patterns) {
        this(patterns, List.of());
    }

    public PathPatternDelegationRequestMatcher(List<String> patterns, List<String> excludedPaths) {
        Objects.requireNonNull(patterns, "patterns must not be null");
        if (patterns.isEmpty()) {
            throw new IllegalArgumentException("at least one protected path is required");
        }
        PathPatternParser parser = new PathPatternParser();
        this.patterns = patterns.stream()
                .map(PathPatternDelegationRequestMatcher::requireServicePattern)
                .map(parser::parse)
                .toList();
        this.excludedPatterns = excludedPaths == null
                ? List.of()
                : excludedPaths.stream()
                        .filter(p -> p != null && !p.isBlank())
                        .map(PathPatternDelegationRequestMatcher::requireExactExcludedPath)
                        .map(parser::parse)
                        .toList();
    }

    @Override
    public boolean matches(HttpServletRequest request) {
        String requestUri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (!contextPath.isEmpty() && !requestUri.startsWith(contextPath)) {
            return false;
        }
        String applicationPath = contextPath.isEmpty()
                ? requestUri
                : requestUri.substring(contextPath.length());
        PathContainer path = PathContainer.parsePath(applicationPath);
        if (excludedPatterns.stream().anyMatch(pattern -> pattern.matches(path))) {
            return false;
        }
        return patterns.stream().anyMatch(pattern -> pattern.matches(path));
    }

    private static String requireServicePattern(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("protected path must not be blank");
        }
        String pattern = value.trim();
        boolean internalPattern = pattern.equals("/internal")
                || pattern.startsWith("/internal/");
        boolean adminPattern = pattern.equals("/admin/v1")
                || pattern.startsWith("/admin/v1/");
        boolean exactApiPath = pattern.startsWith("/api/")
                && !pattern.contains("*");
        boolean resourceScopedApiPattern = isResourceScopedApiPattern(pattern);
        if (!internalPattern && !adminPattern && !exactApiPath && !resourceScopedApiPattern) {
            throw new IllegalArgumentException(
                    "delegation protected paths must remain below /internal, /admin/v1, resource-scoped /api/v1/<resource>, or be exact /api paths: " + pattern);
        }
        return pattern;
    }

    private static boolean isResourceScopedApiPattern(String pattern) {
        if (!pattern.startsWith("/api/v1/")) {
            return false;
        }
        String remainder = pattern.substring("/api/v1/".length());
        int slash = remainder.indexOf('/');
        if (slash <= 0) {
            return false;
        }
        String resourceSegment = remainder.substring(0, slash);
        return !resourceSegment.contains("*");
    }

    private static String requireExactExcludedPath(String value) {
        String pattern = value.trim();
        if (!pattern.startsWith("/") || pattern.contains("*")) {
            throw new IllegalArgumentException("delegation excluded path must be an exact path without wildcards: " + pattern);
        }
        return pattern;
    }
}
