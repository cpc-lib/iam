package cc.ivera.iam.security.delegation;

import cc.ivera.iam.common.security.internal.InternalServiceTokenCodec;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Fail-Closed service identity and tenant-scope authentication for {@code /internal/**}. */
public final class InternalServiceTokenFilter extends OncePerRequestFilter {

    public static final String AUTHENTICATED_ATTRIBUTE =
            InternalServiceTokenFilter.class.getName() + ".AUTHENTICATED";
    public static final String SERVICE_ATTRIBUTE =
            InternalServiceTokenFilter.class.getName() + ".SERVICE";
    public static final String TENANT_ID_ATTRIBUTE =
            InternalServiceTokenFilter.class.getName() + ".TENANT_ID";

    private static final Logger log = LoggerFactory.getLogger(InternalServiceTokenFilter.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final Pattern BOOTSTRAP_TENANT_PATH = Pattern.compile(
            "/internal/v1/authorization/tenants/([0-9]+)/bootstrap-permissions");
    private static final Set<String> PLATFORM_PATHS = Set.of(
            "/internal/v1/shares/reconcile-expired",
            "/internal/v1/auth/sessions/reconcile-orphans",
            "/internal/v1/files/reconcile-quotas");

    private final InternalServiceTokenCodec tokenCodec;
    private final String headerName;
    private final RequestMatcher protectedRequestMatcher;
    private final Map<String, Set<String>> allowedCallers;
    private final RequestTraceIdResolver traceIdResolver;

    public InternalServiceTokenFilter(
            String expectedSecret,
            String headerName,
            RequestMatcher protectedRequestMatcher,
            Map<String, ? extends Collection<String>> allowedCallers,
            RequestTraceIdResolver traceIdResolver) {
        this.tokenCodec = new InternalServiceTokenCodec(expectedSecret);
        this.headerName = (headerName == null || headerName.isBlank()) ? "X-IAM-Internal-Token" : headerName.trim();
        this.protectedRequestMatcher = Objects.requireNonNull(protectedRequestMatcher, "protectedRequestMatcher must not be null");
        this.allowedCallers = normalizeAllowedCallers(allowedCallers);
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
        String traceId = normalizeTraceId(traceIdResolver.resolve(request));
        Optional<InternalServiceTokenCodec.ScopedToken> verified =
                tokenCodec.verify(request.getHeader(headerName));
        if (verified.isEmpty()) {
            log.warn("Internal service authentication denied: service=unavailable, tenantId=unavailable, path={}, traceId={}, reason=invalid-token",
                    request.getRequestURI(), traceId);
            writeError(response, HttpServletResponse.SC_UNAUTHORIZED,
                    "IAM_INTERNAL_AUTH_REQUIRED", "Internal service authentication required", traceId);
            return;
        }

        InternalServiceTokenCodec.ScopedToken token = verified.get();
        CachedBodyHttpServletRequest wrappedRequest = new CachedBodyHttpServletRequest(request);
        Long requestedTenantId = resolveRequestTenantId(wrappedRequest);
        Set<String> allowedTenants = allowedCallers.get(token.serviceName());
        boolean serviceAllowed = allowedTenants != null;
        boolean tenantAllowed = serviceAllowed && (allowedTenants.contains("*")
                || allowedTenants.contains(Long.toString(token.tenantId())));
        if (!tenantAllowed || requestedTenantId == null || requestedTenantId != token.tenantId()) {
            String reason = !serviceAllowed ? "service-not-allowed"
                    : !tenantAllowed ? "tenant-not-allowed"
                    : "request-tenant-mismatch";
            log.warn("Internal service scope denied: service={}, tenantId={}, requestedTenantId={}, path={}, traceId={}, reason={}",
                    token.serviceName(), token.tenantId(),
                    requestedTenantId == null ? "unavailable" : requestedTenantId,
                    request.getRequestURI(), traceId, reason);
            writeError(response, HttpServletResponse.SC_FORBIDDEN,
                    "IAM_INTERNAL_SCOPE_DENIED", "Internal service tenant scope denied", traceId);
            return;
        }

        request.setAttribute(AUTHENTICATED_ATTRIBUTE, Boolean.TRUE);
        request.setAttribute(SERVICE_ATTRIBUTE, token.serviceName());
        request.setAttribute(TENANT_ID_ATTRIBUTE, token.tenantId());
        log.info("Internal service request authenticated: service={}, tenantId={}, path={}, traceId={}",
                token.serviceName(), token.tenantId(), request.getRequestURI(), traceId);
        filterChain.doFilter(wrappedRequest, response);
    }

    private static Long resolveRequestTenantId(CachedBodyHttpServletRequest request) {
        Set<Long> tenantIds = new HashSet<>();
        if (!addQueryTenantIds(request, "tenantId", tenantIds)
                || !addQueryTenantIds(request, "t", tenantIds)) {
            return null;
        }

        String path = request.getRequestURI();
        Matcher bootstrapMatcher = BOOTSTRAP_TENANT_PATH.matcher(path);
        if (bootstrapMatcher.find() && !addTenantId(bootstrapMatcher.group(1), tenantIds)) {
            return null;
        }
        boolean platformPath = PLATFORM_PATHS.contains(path);
        if (platformPath) {
            tenantIds.add(0L);
        }
        if (request.body.length > 0) {
            try {
                JsonNode root = OBJECT_MAPPER.readTree(request.body);
                if (root != null && root.isObject() && root.has("tenantId")) {
                    JsonNode tenantNode = root.get("tenantId");
                    String rawTenant = tenantNode.isTextual() ? tenantNode.textValue() : tenantNode.toString();
                    if (!addTenantId(rawTenant, tenantIds)) {
                        return null;
                    }
                }
            } catch (IOException | RuntimeException exception) {
                return null;
            }
        }
        if (tenantIds.size() != 1) {
            return null;
        }
        long tenantId = tenantIds.iterator().next();
        return tenantId == 0L && !platformPath ? null : tenantId;
    }

    private static boolean addQueryTenantIds(
            HttpServletRequest request,
            String parameterName,
            Set<Long> tenantIds) {
        String[] values = request.getParameterValues(parameterName);
        if (values == null) {
            return true;
        }
        for (String value : values) {
            if (!addTenantId(value, tenantIds)) {
                return false;
            }
        }
        return true;
    }

    private static boolean addTenantId(String rawTenantId, Set<Long> tenantIds) {
        if (rawTenantId == null || !rawTenantId.matches("0|[1-9][0-9]{0,18}")) {
            return false;
        }
        try {
            tenantIds.add(Long.parseLong(rawTenantId));
            return true;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    private static Map<String, Set<String>> normalizeAllowedCallers(
            Map<String, ? extends Collection<String>> configuredCallers) {
        Map<String, Set<String>> normalized = new HashMap<>();
        if (configuredCallers == null) {
            return Map.of();
        }
        configuredCallers.forEach((service, tenants) -> {
            if (service == null || service.isBlank()) {
                return;
            }
            Set<String> normalizedTenants = new HashSet<>();
            if (tenants != null) {
                tenants.stream().filter(Objects::nonNull).map(String::trim).forEach(normalizedTenants::add);
            }
            normalized.put(service.trim(), Set.copyOf(normalizedTenants));
        });
        return Map.copyOf(normalized);
    }

    private static void writeError(
            HttpServletResponse response,
            int status,
            String code,
            String message,
            String traceId) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding("UTF-8");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        response.getWriter().write(
                "{\"success\":false,\"code\":\"" + code + "\",\"message\":\"" + message
                        + "\",\"traceId\":\"" + traceId + "\"}");
    }

    private static String normalizeTraceId(String value) {
        if (value == null || !value.matches("[A-Za-z0-9._:-]{8,128}")) {
            return "trace-unavailable";
        }
        return value;
    }

    private static final class CachedBodyHttpServletRequest extends HttpServletRequestWrapper {

        private final byte[] body;

        private CachedBodyHttpServletRequest(HttpServletRequest request) throws IOException {
            super(request);
            this.body = request.getInputStream().readAllBytes();
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream input = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public boolean isFinished() {
                    return input.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener readListener) {
                    // Synchronous replay of an already buffered request body.
                }

                @Override
                public int read() {
                    return input.read();
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }

        @Override
        public int getContentLength() {
            return body.length;
        }

        @Override
        public long getContentLengthLong() {
            return body.length;
        }
    }
}
