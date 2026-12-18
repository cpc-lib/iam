package cc.ivera.iam.common.web.client;

import cc.ivera.iam.common.security.internal.InternalServiceTokenCodec;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.MDC;
import org.springframework.core.env.Environment;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared resilient {@link RestClient} factory for internal service-to-service HTTP calls (DEF-007 / DEF-087).
 * Enforces explicit connect/read timeouts, propagates tracing context, and derives a service-and-tenant-scoped
 * {@code X-IAM-Internal-Token} for each request instead of transmitting the shared master secret.
 */
public final class InternalRestClientFactory {

    public static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(2);
    public static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(5);
    public static final String TRACE_ID_HEADER = "X-Trace-Id";
    public static final String TRACEPARENT_HEADER = "traceparent";
    public static final String INTERNAL_TOKEN_HEADER = "X-IAM-Internal-Token";

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final Pattern INTERNAL_AUTHZ_TENANT_PATH = Pattern.compile(
            "/internal/v1/authorization/tenants/([0-9]+)/(?:bootstrap-permissions|permission-version-bump|sync-entitlement|catalog/register)");
    private static final Set<String> PLATFORM_PATHS = Set.of(
            "/internal/v1/shares/reconcile-expired",
            "/internal/v1/auth/sessions/reconcile-orphans",
            "/internal/v1/files/reconcile-quotas");

    private static volatile Environment springEnvironment;

    private InternalRestClientFactory() {
    }

    public static void setEnvironment(Environment environment) {
        springEnvironment = environment;
    }

    public static RestClient create(String baseUrl) {
        return create(baseUrl, DEFAULT_CONNECT_TIMEOUT, DEFAULT_READ_TIMEOUT, null);
    }

    static String resolveDefaultInternalToken() {
        Environment envRef = springEnvironment;
        if (envRef != null) {
            String fromSpring = envRef.getProperty("iam.security.internal-token.secret");
            if (fromSpring != null && !fromSpring.isBlank()) {
                return fromSpring.trim();
            }
        }
        String prop = System.getProperty("iam.security.internal-token.secret");
        if (prop != null && !prop.isBlank()) {
            return prop.trim();
        }
        String env = System.getenv("IAM_INTERNAL_SERVICE_TOKEN");
        return (env == null || env.isBlank()) ? null : env.trim();
    }

    static String resolveServiceName() {
        Environment envRef = springEnvironment;
        if (envRef != null) {
            String fromSpring = envRef.getProperty("spring.application.name");
            if (fromSpring != null && !fromSpring.isBlank()) {
                return fromSpring.trim();
            }
        }
        String prop = System.getProperty("spring.application.name");
        return prop == null || prop.isBlank() ? null : prop.trim();
    }

    public static RestClient create(
            String baseUrl,
            Duration connectTimeout,
            Duration readTimeout,
            String internalTokenSecret) {
        Objects.requireNonNull(baseUrl, "baseUrl must not be null");
        Duration resolvedConnect = connectTimeout == null ? DEFAULT_CONNECT_TIMEOUT : connectTimeout;
        Duration resolvedRead = readTimeout == null ? DEFAULT_READ_TIMEOUT : readTimeout;

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(resolvedConnect);
        requestFactory.setReadTimeout(resolvedRead);
        InterServiceResilienceGuard resilienceGuard = new InterServiceResilienceGuard(baseUrl);

        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .requestInterceptor((request, body, execution) -> {
                    if (!request.getHeaders().containsKey(TRACE_ID_HEADER)) {
                        String traceId = MDC.get("traceId");
                        if (traceId == null || traceId.isBlank()) {
                            traceId = UUID.randomUUID().toString();
                        }
                        request.getHeaders().add(TRACE_ID_HEADER, traceId);
                    }
                    if (!request.getHeaders().containsKey(TRACEPARENT_HEADER)) {
                        String traceparent = MDC.get("traceparent");
                        if (traceparent != null && !traceparent.isBlank()) {
                            request.getHeaders().add(TRACEPARENT_HEADER, traceparent);
                        }
                    }
                    String effectiveSecret = (internalTokenSecret != null && !internalTokenSecret.isBlank())
                            ? internalTokenSecret.trim()
                            : resolveDefaultInternalToken();
                    if (effectiveSecret != null && !effectiveSecret.isBlank()) {
                        String serviceName = resolveServiceName();
                        Long tenantId = resolveRequestTenantId(request.getURI(), body);
                        if (serviceName == null || tenantId == null) {
                            throw new IllegalStateException("Unable to derive internal service token scope");
                        }
                        String scopedToken = new InternalServiceTokenCodec(effectiveSecret)
                                .issue(serviceName, tenantId);
                        request.getHeaders().set(INTERNAL_TOKEN_HEADER, scopedToken);
                    }
                    return resilienceGuard.execute(
                            () -> execution.execute(request, body),
                            response -> {
                                try {
                                    int status = response.getStatusCode().value();
                                    return status >= 500 || status == 429;
                                } catch (Exception ex) {
                                    return true;
                                }
                            });
                })
                .build();
    }

    static Long resolveRequestTenantId(URI uri, byte[] body) {
        Set<Long> tenantIds = new HashSet<>();
        var queryParams = UriComponentsBuilder.fromUri(uri).build().getQueryParams();
        if (!addTenantValues(queryParams.get("tenantId"), tenantIds)
                || !addTenantValues(queryParams.get("t"), tenantIds)) {
            return null;
        }

        String path = uri.getPath();
        Matcher bootstrapMatcher = INTERNAL_AUTHZ_TENANT_PATH.matcher(path);
        if (bootstrapMatcher.find() && !addTenantId(bootstrapMatcher.group(1), tenantIds)) {
            return null;
        }
        boolean platformPath = PLATFORM_PATHS.contains(path);
        if (platformPath) {
            tenantIds.add(0L);
        }
        if (body != null && body.length > 0) {
            try {
                JsonNode root = OBJECT_MAPPER.readTree(body);
                if (root != null && root.isObject() && root.has("tenantId")) {
                    JsonNode tenantNode = root.get("tenantId");
                    String rawTenant = tenantNode.isTextual() ? tenantNode.textValue() : tenantNode.toString();
                    if (!addTenantId(rawTenant, tenantIds)) {
                        return null;
                    }
                }
            } catch (Exception exception) {
                return null;
            }
        }
        if (tenantIds.size() != 1) {
            return null;
        }
        long tenantId = tenantIds.iterator().next();
        return tenantId == 0L && !platformPath ? null : tenantId;
    }

    private static boolean addTenantValues(List<String> values, Set<Long> tenantIds) {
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
}
