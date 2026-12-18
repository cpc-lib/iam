package cc.ivera.iam.gateway.security;

import cc.ivera.iam.gateway.delegation.AuthenticatedGatewayPrincipal;
import cc.ivera.iam.gateway.delegation.GatewayDelegationFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.ratelimit.RateLimiter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Objects;
import java.util.UUID;

import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR;

/**
 * DEF-170 ①: Tenant-scoped API rate limiter guarding against noisy-neighbor bursts.
 * Executes after {@link GatewayAccessAuthenticationFilter} using the authoritatively
 * verified {@link AuthenticatedGatewayPrincipal#tenantId()} (never client-supplied headers)
 * and fails closed with HTTP 429 {@code IAM_TENANT_RATE_LIMIT_EXCEEDED} when the tenant's
 * token bucket is exhausted or the Redis limiter reports unavailability.
 */
public final class TenantRateLimitGlobalFilter implements GlobalFilter, Ordered {

    public static final int ORDER = Ordered.HIGHEST_PRECEDENCE + 1_500;
    public static final String TENANT_LIMIT_ROUTE_ID = "iam-tenant-global";

    private final RateLimiter<?> rateLimiter;

    public TenantRateLimitGlobalFilter(RateLimiter<?> rateLimiter) {
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter must not be null");
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        AuthenticatedGatewayPrincipal principal = exchange.getAttribute(
                GatewayDelegationFilter.AUTHENTICATED_PRINCIPAL_ATTRIBUTE);
        if (principal == null) {
            // Public/unauthenticated routes are bounded by the IP login/bootstrap rate limiter.
            return chain.filter(exchange);
        }
        String tenantKey = "tenant:" + principal.tenantId();
        Route route = exchange.getAttribute(GATEWAY_ROUTE_ATTR);
        String routeId = route != null && route.getId() != null ? route.getId() : TENANT_LIMIT_ROUTE_ID;
        String traceId = principal.requestId() != null && !principal.requestId().isBlank()
                ? principal.requestId()
                : UUID.randomUUID().toString();

        return rateLimiter.isAllowed(routeId, tenantKey)
                .onErrorReturn(new RateLimiter.Response(
                        false, java.util.Map.of("X-RateLimit-Reason", "RATE_LIMITER_ERROR")))
                .flatMap(response -> {
                    if (response.getHeaders() != null) {
                        response.getHeaders().forEach((name, value) ->
                                exchange.getResponse().getHeaders().set(name, value));
                    }
                    if (response.isAllowed()) {
                        return chain.filter(exchange);
                    }
                    return GatewaySecurityErrorWriter.reject(
                            exchange,
                            HttpStatus.TOO_MANY_REQUESTS,
                            "IAM_TENANT_RATE_LIMIT_EXCEEDED",
                            "Tenant API rate limit exceeded",
                            traceId);
                });
    }

    @Override
    public int getOrder() {
        return ORDER;
    }
}
