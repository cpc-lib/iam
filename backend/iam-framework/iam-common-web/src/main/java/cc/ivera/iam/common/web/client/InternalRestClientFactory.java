package cc.ivera.iam.common.web.client;

import org.slf4j.MDC;
import org.springframework.core.env.Environment;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Objects;
import java.util.UUID;

/**
 * Shared resilient {@link RestClient} factory for internal service-to-service HTTP calls (DEF-007 / DEF-087).
 * Enforces explicit connect/read timeouts, propagates {@code X-Trace-Id} from MDC, and automatically
 * attaches {@code X-IAM-Internal-Token} from Spring {@link Environment}, system properties, or env vars.
 */
public final class InternalRestClientFactory {

    public static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(2);
    public static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(5);
    public static final String TRACE_ID_HEADER = "X-Trace-Id";
    public static final String TRACEPARENT_HEADER = "traceparent";
    public static final String INTERNAL_TOKEN_HEADER = "X-IAM-Internal-Token";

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

    public static RestClient create(
            String baseUrl,
            Duration connectTimeout,
            Duration readTimeout,
            String internalToken) {
        Objects.requireNonNull(baseUrl, "baseUrl must not be null");
        Duration resolvedConnect = connectTimeout == null ? DEFAULT_CONNECT_TIMEOUT : connectTimeout;
        Duration resolvedRead = readTimeout == null ? DEFAULT_READ_TIMEOUT : readTimeout;

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(resolvedConnect);
        requestFactory.setReadTimeout(resolvedRead);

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
                    String effectiveToken = (internalToken != null && !internalToken.isBlank())
                            ? internalToken
                            : resolveDefaultInternalToken();
                    if (effectiveToken != null && !effectiveToken.isBlank()
                            && !request.getHeaders().containsKey(INTERNAL_TOKEN_HEADER)) {
                        request.getHeaders().add(INTERNAL_TOKEN_HEADER, effectiveToken);
                    }
                    return execution.execute(request, body);
                })
                .build();
    }
}
