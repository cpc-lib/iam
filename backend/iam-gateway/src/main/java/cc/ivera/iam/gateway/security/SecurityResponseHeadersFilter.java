package cc.ivera.iam.gateway.security;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Attaches baseline OWASP HTTP security response headers to every gateway response
 * before commit — covering both proxied routes ({@link GlobalFilter}) and local WebFlux
 * endpoints such as {@code /internal/v1/gateway/delegation-jwks.json} ({@link WebFilter})
 * (DEF-024, DEF-117). Sensitive {@code /api/**} and {@code /admin/**} endpoints
 * additionally receive {@code Cache-Control: no-store} when no explicit cache policy
 * was set by the upstream service.
 */
@Component
public final class SecurityResponseHeadersFilter implements WebFilter, GlobalFilter, Ordered {

    static final String X_CONTENT_TYPE_OPTIONS = "X-Content-Type-Options";
    static final String X_FRAME_OPTIONS = "X-Frame-Options";
    static final String REFERRER_POLICY = "Referrer-Policy";
    static final String PERMISSIONS_POLICY = "Permissions-Policy";
    static final String X_PERMITTED_CROSS_DOMAIN_POLICIES = "X-Permitted-Cross-Domain-Policies";
    static final String STRICT_TRANSPORT_SECURITY = "Strict-Transport-Security";
    private static final String REGISTERED_ATTR = SecurityResponseHeadersFilter.class.getName() + ".REGISTERED";

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        registerBeforeCommitOnce(exchange);
        return chain.filter(exchange);
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        registerBeforeCommitOnce(exchange);
        return chain.filter(exchange);
    }

    private void registerBeforeCommitOnce(ServerWebExchange exchange) {
        if (exchange.getAttributes().putIfAbsent(REGISTERED_ATTR, Boolean.TRUE) == null) {
            exchange.getResponse().beforeCommit(() -> Mono.fromRunnable(() -> applySecurityHeaders(exchange)));
        }
    }

    private void applySecurityHeaders(ServerWebExchange exchange) {
        HttpHeaders responseHeaders = exchange.getResponse().getHeaders();
        setIfAbsent(responseHeaders, X_CONTENT_TYPE_OPTIONS, "nosniff");
        setIfAbsent(responseHeaders, X_FRAME_OPTIONS, "DENY");
        setIfAbsent(responseHeaders, REFERRER_POLICY, "no-referrer");
        setIfAbsent(responseHeaders, PERMISSIONS_POLICY, "geolocation=(), microphone=(), camera=()");
        setIfAbsent(responseHeaders, X_PERMITTED_CROSS_DOMAIN_POLICIES, "none");

        String path = exchange.getRequest().getURI().getRawPath();
        if (path != null && (path.startsWith("/api/") || path.startsWith("/admin/"))) {
            setIfAbsent(responseHeaders, HttpHeaders.CACHE_CONTROL, "no-store");
            setIfAbsent(responseHeaders, HttpHeaders.PRAGMA, "no-cache");
        }

        if (isHttpsRequest(exchange)) {
            setIfAbsent(responseHeaders, STRICT_TRANSPORT_SECURITY, "max-age=31536000; includeSubDomains");
        }
    }

    private boolean isHttpsRequest(ServerWebExchange exchange) {
        String scheme = exchange.getRequest().getURI().getScheme();
        if ("https".equalsIgnoreCase(scheme)) {
            return true;
        }
        String forwardedProto = exchange.getRequest().getHeaders().getFirst("X-Forwarded-Proto");
        return "https".equalsIgnoreCase(forwardedProto);
    }

    private void setIfAbsent(HttpHeaders headers, String name, String value) {
        if (!headers.containsKey(name)) {
            headers.set(name, value);
        }
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 50;
    }
}
