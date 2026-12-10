package com.enterprise.iam.common.web.client;

import org.slf4j.MDC;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Objects;
import java.util.UUID;

/**
 * Shared resilient {@link RestClient} factory for internal service-to-service HTTP calls (DEF-007).
 * Enforces explicit connect/read timeouts, propagates {@code X-Trace-Id} from MDC, and optionally
 * attaches an internal service token header when configured.
 */
public final class InternalRestClientFactory {

    public static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(2);
    public static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(5);
    public static final String TRACE_ID_HEADER = "X-Trace-Id";
    public static final String TRACEPARENT_HEADER = "traceparent";
    public static final String INTERNAL_TOKEN_HEADER = "X-IAM-Internal-Token";

    private InternalRestClientFactory() {
    }

    public static RestClient create(String baseUrl) {
        return create(baseUrl, DEFAULT_CONNECT_TIMEOUT, DEFAULT_READ_TIMEOUT, resolveDefaultInternalToken());
    }

    private static String resolveDefaultInternalToken() {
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
                    if (internalToken != null && !internalToken.isBlank()
                            && !request.getHeaders().containsKey(INTERNAL_TOKEN_HEADER)) {
                        request.getHeaders().add(INTERNAL_TOKEN_HEADER, internalToken);
                    }
                    return execution.execute(request, body);
                })
                .build();
    }
}
