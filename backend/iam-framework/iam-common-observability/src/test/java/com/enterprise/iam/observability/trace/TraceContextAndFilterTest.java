package com.enterprise.iam.observability.trace;

import com.enterprise.iam.observability.autoconfigure.IamObservabilityAutoConfiguration;
import com.enterprise.iam.observability.autoconfigure.IamObservabilityProperties;
import com.enterprise.iam.observability.metrics.IamSecurityMetrics;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.boot.actuate.autoconfigure.metrics.MeterRegistryCustomizer;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TraceContextAndFilterTest {

    @Test
    void parsesValidW3cTraceparentAndGeneratesChildSpan() {
        String inbound = "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01";
        TraceContextConstants.ParsedTraceContext ctx = TraceContextConstants.resolve(inbound, null, "req-12345");

        assertThat(ctx.traceId()).isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");
        assertThat(ctx.spanId()).hasSize(16).isNotEqualTo("00f067aa0ba902b7");
        assertThat(ctx.traceparent()).startsWith("00-4bf92f3577b34da6a3ce929d0e0e4736-").endsWith("-01");
        assertThat(ctx.requestId()).isEqualTo("req-12345");
    }

    @Test
    void rejectsMaliciousCrlfTraceHeaderAndGeneratesFreshHexTraceId() {
        TraceContextConstants.ParsedTraceContext ctx = TraceContextConstants.resolve(
                "invalid-header", "bad\r\ninjected-log", "bad\nreq");

        assertThat(ctx.traceId()).matches("^[0-9a-f]{32}$");
        assertThat(ctx.requestId()).isEqualTo(ctx.traceId());
        assertThat(ctx.traceparent()).matches("^00-[0-9a-f]{32}-[0-9a-f]{16}-01$");
    }

    @Test
    void servletFilterPopulatesMdcAndAlwaysClearsOnExit() throws Exception {
        ServletTraceMdcFilter filter = new ServletTraceMdcFilter();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/admin/v1/users");
        request.addHeader(TraceContextConstants.HEADER_TRACEPARENT,
                "00-11111111111111111111111111111111-2222222222222222-01");
        request.addHeader(TraceContextConstants.HEADER_TENANT_ID, "10001");
        request.addHeader(TraceContextConstants.HEADER_USER_ID, "20002");
        MockHttpServletResponse response = new MockHttpServletResponse();

        AtomicReference<String> observedTraceId = new AtomicReference<>();
        AtomicReference<String> observedTenantId = new AtomicReference<>();
        AtomicReference<String> observedUserId = new AtomicReference<>();

        FilterChain chain = (req, res) -> {
            observedTraceId.set(MDC.get(TraceContextConstants.MDC_TRACE_ID));
            observedTenantId.set(MDC.get(TraceContextConstants.MDC_TENANT_ID));
            observedUserId.set(MDC.get(TraceContextConstants.MDC_USER_ID));
            throw new RuntimeException("boom");
        };

        assertThatThrownBy(() -> filter.doFilter(request, response, chain))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("boom");

        assertThat(observedTraceId.get()).isEqualTo("11111111111111111111111111111111");
        assertThat(observedTenantId.get()).isEqualTo("10001");
        assertThat(observedUserId.get()).isEqualTo("20002");
        assertThat(response.getHeader(TraceContextConstants.HEADER_TRACE_ID))
                .isEqualTo("11111111111111111111111111111111");
        assertThat(response.getHeader(TraceContextConstants.HEADER_TRACEPARENT))
                .startsWith("00-11111111111111111111111111111111-");
        assertThat(MDC.get(TraceContextConstants.MDC_TRACE_ID)).isNull();
        assertThat(MDC.get(TraceContextConstants.MDC_TENANT_ID)).isNull();
        assertThat(MDC.get(TraceContextConstants.MDC_USER_ID)).isNull();
    }

    @Test
    void reactiveFilterPropagatesAndMirrorsTraceHeaders() {
        ReactiveTraceWebFilter filter = new ReactiveTraceWebFilter();
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/shares/1")
                .header(TraceContextConstants.HEADER_TRACE_ID, "trace-abc-9999")
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);

        AtomicReference<String> forwardedTraceId = new AtomicReference<>();
        AtomicReference<String> forwardedTraceparent = new AtomicReference<>();

        filter.filter(exchange, ex -> {
            forwardedTraceId.set(ex.getRequest().getHeaders().getFirst(TraceContextConstants.HEADER_TRACE_ID));
            forwardedTraceparent.set(ex.getRequest().getHeaders().getFirst(TraceContextConstants.HEADER_TRACEPARENT));
            return Mono.empty();
        }).block();

        assertThat(forwardedTraceId.get()).isEqualTo("trace-abc-9999");
        assertThat(forwardedTraceparent.get()).matches("^00-[0-9a-f]{32}-[0-9a-f]{16}-01$");
        assertThat(exchange.getResponse().getHeaders().getFirst(TraceContextConstants.HEADER_TRACE_ID))
                .isEqualTo("trace-abc-9999");
    }

    @Test
    void securityMetricsAndCommonTagsRegisterOnMeterRegistry() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        IamObservabilityAutoConfiguration config = new IamObservabilityAutoConfiguration();
        MockEnvironment env = new MockEnvironment().withProperty("spring.application.name", "iam-test-service");
        env.setActiveProfiles("prod");
        IamObservabilityProperties props = new IamObservabilityProperties();

        MeterRegistryCustomizer<io.micrometer.core.instrument.MeterRegistry> customizer =
                config.iamCommonTagsMeterRegistryCustomizer(env, props);
        customizer.customize(registry);

        IamSecurityMetrics metrics = new IamSecurityMetrics(registry);
        metrics.recordPepDecision("user", "create", "ALLOW", Duration.ofMillis(12));
        metrics.recordPdpDecision("DENY", "IAM_AUTHZ_NO_MATCHING_GRANT", Duration.ofMillis(4));
        metrics.recordAuthAttempt("SUCCESS");
        metrics.recordRefreshAttempt("IAM_AUTH_TOKEN_REUSE");

        assertThat(registry.get(IamSecurityMetrics.METRIC_PEP_DECISIONS)
                .tag("application", "iam-test-service")
                .tag("env", "prod")
                .tag("resource", "user")
                .tag("operation", "create")
                .tag("outcome", "ALLOW")
                .counter()
                .count()).isEqualTo(1.0);
        assertThat(registry.get(IamSecurityMetrics.METRIC_PEP_DECISION_DURATION)
                .tag("resource", "user")
                .timer()
                .count()).isEqualTo(1L);
        assertThat(registry.get(IamSecurityMetrics.METRIC_PDP_DECISIONS)
                .tag("decision", "DENY")
                .tag("reason", "IAM_AUTHZ_NO_MATCHING_GRANT")
                .counter()
                .count()).isEqualTo(1.0);
        assertThat(registry.get(IamSecurityMetrics.METRIC_PDP_DECISION_DURATION)
                .tag("decision", "DENY")
                .timer()
                .count()).isEqualTo(1L);
        assertThat(registry.get(IamSecurityMetrics.METRIC_AUTH_ATTEMPTS)
                .tag("outcome", "SUCCESS")
                .counter()
                .count()).isEqualTo(1.0);
        assertThat(registry.get(IamSecurityMetrics.METRIC_AUTH_REFRESH_ATTEMPTS)
                .tag("outcome", "IAM_AUTH_TOKEN_REUSE")
                .counter()
                .count()).isEqualTo(1.0);
    }

    @Test
    void currentTraceIdReadsFromMdcOrFallsBackToValidHex32() {
        MDC.remove(TraceContextConstants.MDC_TRACE_ID);
        assertThat(TraceContextConstants.currentTraceId()).matches("^[0-9a-f]{32}$");

        MDC.put(TraceContextConstants.MDC_TRACE_ID, "abcd1234abcd1234abcd1234abcd1234");
        try {
            assertThat(TraceContextConstants.currentTraceId()).isEqualTo("abcd1234abcd1234abcd1234abcd1234");
        } finally {
            MDC.remove(TraceContextConstants.MDC_TRACE_ID);
        }
    }
}
