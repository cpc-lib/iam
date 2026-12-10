package com.enterprise.iam.security.permission;

import com.enterprise.iam.common.security.delegation.TrustedRequestContext;
import com.enterprise.iam.security.delegation.TrustedRequestContextResolver;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Server-side PEP: enforces {@link RequirePermission} before the handler runs.
 * Only a verified delegation context is accepted; DENY or an unavailable PDP
 * rejects the request (Fail-Closed, SPEC 1.5 / D-7 / DEF-068).
 */
public final class PermissionEnforcementInterceptor implements HandlerInterceptor {

    private static final List<String> INSTANCE_ID_PATH_VARS = List.of(
            "id", "fileId", "shareId", "userId", "roleId", "tenantId",
            "organizationId", "departmentId", "teamId", "positionId", "businessKey", "decisionId");

    @FunctionalInterface
    public interface DecisionMetricsRecorder {
        DecisionMetricsRecorder NOOP = (resource, operation, outcome, duration) -> {
        };

        void record(String resource, String operation, String outcome, Duration duration);
    }

    private final PermissionDecisionClient decisionClient;
    private final DecisionMetricsRecorder metricsRecorder;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public PermissionEnforcementInterceptor(PermissionDecisionClient decisionClient) {
        this(decisionClient, DecisionMetricsRecorder.NOOP);
    }

    public PermissionEnforcementInterceptor(
            PermissionDecisionClient decisionClient,
            DecisionMetricsRecorder metricsRecorder) {
        this.decisionClient = Objects.requireNonNull(decisionClient);
        this.metricsRecorder = metricsRecorder == null ? DecisionMetricsRecorder.NOOP : metricsRecorder;
    }

    @Override
    public boolean preHandle(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler) throws IOException {
        RequirePermission permission = resolvePermission(handler);
        if (permission == null) {
            return true;
        }
        Optional<TrustedRequestContext> trusted = TrustedRequestContextResolver.current(request);
        if (trusted.isEmpty()) {
            metricsRecorder.record(permission.resource(), permission.operation(), "UNAUTHENTICATED", Duration.ZERO);
            reject(request, response, HttpServletResponse.SC_UNAUTHORIZED,
                    "IAM_AUTHENTICATION_REQUIRED", "Authentication required");
            return false;
        }
        TrustedRequestContext context = trusted.orElseThrow();
        long startNanos = System.nanoTime();
        PermissionDecisionClient.Decision decision;
        try {
            decision = decisionClient.decide(new PermissionCheckCommand(
                    context.tenantId(),
                    context.subjectId(),
                    context.sessionId(),
                    permission.resource(),
                    permission.operation(),
                    resolveResourceInstanceId(request),
                    resolveRequestId(request),
                    buildContext(request)));
        } catch (RuntimeException exception) {
            decision = PermissionDecisionClient.Decision.UNAVAILABLE;
        }
        Duration elapsed = Duration.ofNanos(Math.max(0L, System.nanoTime() - startNanos));
        metricsRecorder.record(permission.resource(), permission.operation(), decision.name(), elapsed);
        if (decision == PermissionDecisionClient.Decision.ALLOW) {
            return true;
        }
        if (decision == PermissionDecisionClient.Decision.DENY) {
            reject(request, response, HttpServletResponse.SC_FORBIDDEN,
                    "IAM_AUTHORIZATION_DENIED", "Permission denied");
        } else {
            reject(request, response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                    "IAM_AUTHORIZATION_UNAVAILABLE", "Authorization temporarily unavailable");
        }
        return false;
    }

    private static RequirePermission resolvePermission(Object handler) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return null;
        }
        RequirePermission annotation = handlerMethod.getMethodAnnotation(RequirePermission.class);
        if (annotation != null) {
            return annotation;
        }
        return AnnotatedElementUtils.findMergedAnnotation(
                handlerMethod.getBeanType(), RequirePermission.class);
    }

    @SuppressWarnings("unchecked")
    private static String resolveResourceInstanceId(HttpServletRequest request) {
        Object attr = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (!(attr instanceof Map<?, ?> vars) || vars.isEmpty()) {
            return null;
        }
        for (String key : INSTANCE_ID_PATH_VARS) {
            Object val = vars.get(key);
            if (val != null) {
                String text = val.toString().trim();
                if (!text.isEmpty()) {
                    return text;
                }
            }
        }
        return null;
    }

    private static String resolveRequestId(HttpServletRequest request) {
        String value = request.getHeader("X-Request-Id");
        if (value != null && value.matches("[A-Za-z0-9._:-]{8,128}")) {
            return value;
        }
        return UUID.randomUUID().toString();
    }

    private static Map<String, Object> buildContext(HttpServletRequest request) {
        Map<String, Object> context = new LinkedHashMap<>();
        context.put("httpMethod", request.getMethod());
        context.put("path", request.getRequestURI());
        if (request.getRemoteAddr() != null && !request.getRemoteAddr().isBlank()) {
            context.put("clientIp", request.getRemoteAddr());
        }
        String teamIdsHeader = request.getHeader("X-Team-Ids");
        if (teamIdsHeader != null && !teamIdsHeader.isBlank()) {
            List<Long> teamIds = Arrays.stream(teamIdsHeader.split(","))
                    .map(String::trim)
                    .filter(s -> s.matches("\\d+"))
                    .map(Long::parseLong)
                    .toList();
            if (!teamIds.isEmpty()) {
                context.put("teamIds", teamIds);
            }
        }
        return context;
    }

    private void reject(
            HttpServletRequest request,
            HttpServletResponse response,
            int status,
            String code,
            String message) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("success", false);
        body.put("code", code);
        body.put("message", message);
        body.put("traceId", resolveRequestId(request));
        response.getWriter().write(objectMapper.writeValueAsString(body));
    }
}
