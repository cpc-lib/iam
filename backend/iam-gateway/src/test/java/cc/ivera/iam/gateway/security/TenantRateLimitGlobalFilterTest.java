package cc.ivera.iam.gateway.security;

import cc.ivera.iam.gateway.delegation.AuthenticatedGatewayPrincipal;
import cc.ivera.iam.gateway.delegation.GatewayDelegationFilter;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.ratelimit.RateLimiter;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Verifies DEF-170 ① per-tenant gateway rate limiting (allow, 429 reject, Fail-Closed on error, public passthrough).
 */
class TenantRateLimitGlobalFilterTest {

    @Test
    void allowsRequestWithinTenantQuotaAndPropagatesRateLimitHeaders() {
        @SuppressWarnings("unchecked")
        RateLimiter<Object> limiter = mock(RateLimiter.class);
        when(limiter.isAllowed(eq(TenantRateLimitGlobalFilter.TENANT_LIMIT_ROUTE_ID), eq("tenant:1001")))
                .thenReturn(Mono.just(new RateLimiter.Response(true, Map.of("X-RateLimit-Remaining", "99"))));

        TenantRateLimitGlobalFilter filter = new TenantRateLimitGlobalFilter(limiter);
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/admin/v1/users").build());
        exchange.getAttributes().put(
                GatewayDelegationFilter.AUTHENTICATED_PRINCIPAL_ATTRIBUTE,
                new AuthenticatedGatewayPrincipal(1001L, 2001L, 3001L, "req-tenant-0001"));

        AtomicBoolean passed = new AtomicBoolean(false);
        GatewayFilterChain chain = ex -> {
            passed.set(true);
            return Mono.empty();
        };

        filter.filter(exchange, chain).block();
        assertThat(passed).isTrue();
        assertThat(exchange.getResponse().getHeaders().getFirst("X-RateLimit-Remaining")).isEqualTo("99");
    }

    @Test
    void rejectsWith429WhenTenantBucketExhausted() {
        @SuppressWarnings("unchecked")
        RateLimiter<Object> limiter = mock(RateLimiter.class);
        when(limiter.isAllowed(eq(TenantRateLimitGlobalFilter.TENANT_LIMIT_ROUTE_ID), eq("tenant:1001")))
                .thenReturn(Mono.just(new RateLimiter.Response(false, Map.of("X-RateLimit-Remaining", "0"))));

        TenantRateLimitGlobalFilter filter = new TenantRateLimitGlobalFilter(limiter);
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/admin/v1/users").build());
        exchange.getAttributes().put(
                GatewayDelegationFilter.AUTHENTICATED_PRINCIPAL_ATTRIBUTE,
                new AuthenticatedGatewayPrincipal(1001L, 2001L, 3001L, "req-tenant-0002"));

        AtomicBoolean passed = new AtomicBoolean(false);
        filter.filter(exchange, ex -> {
            passed.set(true);
            return Mono.empty();
        }).block();

        assertThat(passed).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        String body = exchange.getResponse().getBodyAsString().block();
        assertThat(body).contains("IAM_TENANT_RATE_LIMIT_EXCEEDED");
    }

    @Test
    void failsClosedWith429OnLimiterError() {
        @SuppressWarnings("unchecked")
        RateLimiter<Object> limiter = mock(RateLimiter.class);
        when(limiter.isAllowed(eq(TenantRateLimitGlobalFilter.TENANT_LIMIT_ROUTE_ID), eq("tenant:2002")))
                .thenReturn(Mono.error(new RuntimeException("redis timeout")));

        TenantRateLimitGlobalFilter filter = new TenantRateLimitGlobalFilter(limiter);
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/v1/shares").build());
        exchange.getAttributes().put(
                GatewayDelegationFilter.AUTHENTICATED_PRINCIPAL_ATTRIBUTE,
                new AuthenticatedGatewayPrincipal(2002L, 3001L, 4001L, "req-tenant-0003"));

        filter.filter(exchange, ex -> Mono.empty()).block();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    }

    @Test
    void passesThroughUnauthenticatedPublicRoutes() {
        @SuppressWarnings("unchecked")
        RateLimiter<Object> limiter = mock(RateLimiter.class);
        TenantRateLimitGlobalFilter filter = new TenantRateLimitGlobalFilter(limiter);
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/.well-known/jwks.json").build());

        AtomicBoolean passed = new AtomicBoolean(false);
        filter.filter(exchange, ex -> {
            passed.set(true);
            return Mono.empty();
        }).block();
        assertThat(passed).isTrue();
    }
}
