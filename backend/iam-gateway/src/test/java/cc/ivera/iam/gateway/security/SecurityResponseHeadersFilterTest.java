package cc.ivera.iam.gateway.security;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies OWASP baseline HTTP security response headers on gateway responses (DEF-024).
 */
class SecurityResponseHeadersFilterTest {

    private final SecurityResponseHeadersFilter filter = new SecurityResponseHeadersFilter();

    @Test
    void attachesOwaspAndNoStoreHeadersOnApiRequestsOverHttps() {
        MockServerHttpRequest request = MockServerHttpRequest
                .get("https://iam.example.com/api/v1/users/me")
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);
        GatewayFilterChain chain = ex -> ex.getResponse().setComplete();

        filter.filter(exchange, chain).block();

        HttpHeaders headers = exchange.getResponse().getHeaders();
        assertThat(headers.getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(headers.getFirst("X-Frame-Options")).isEqualTo("DENY");
        assertThat(headers.getFirst("Referrer-Policy")).isEqualTo("no-referrer");
        assertThat(headers.getFirst("Permissions-Policy")).isEqualTo("geolocation=(), microphone=(), camera=()");
        assertThat(headers.getFirst("X-Permitted-Cross-Domain-Policies")).isEqualTo("none");
        assertThat(headers.getFirst(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
        assertThat(headers.getFirst(HttpHeaders.PRAGMA)).isEqualTo("no-cache");
        assertThat(headers.getFirst("Strict-Transport-Security")).isEqualTo("max-age=31536000; includeSubDomains");
    }

    @Test
    void doesNotForceNoStoreOnNonApiPathsAndPreservesExplicitUpstreamHeaders() {
        MockServerHttpRequest request = MockServerHttpRequest
                .get("http://localhost:8080/actuator/health")
                .header("X-Forwarded-Proto", "https")
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);
        GatewayFilterChain chain = ex -> {
            ex.getResponse().getHeaders().set("X-Frame-Options", "SAMEORIGIN");
            return ex.getResponse().setComplete();
        };

        filter.filter(exchange, chain).block();

        HttpHeaders headers = exchange.getResponse().getHeaders();
        assertThat(headers.getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(headers.getFirst("X-Frame-Options")).isEqualTo("SAMEORIGIN");
        assertThat(headers.containsKey(HttpHeaders.CACHE_CONTROL)).isFalse();
        assertThat(headers.getFirst("Strict-Transport-Security")).isEqualTo("max-age=31536000; includeSubDomains");
    }

    @Test
    void omitsHstsOverPlainHttp() {
        MockServerHttpRequest request = MockServerHttpRequest
                .get("http://localhost:8080/admin/v1/navigation/schema")
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);
        GatewayFilterChain chain = ex -> ex.getResponse().setComplete();

        filter.filter(exchange, chain).block();

        HttpHeaders headers = exchange.getResponse().getHeaders();
        assertThat(headers.getFirst(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
        assertThat(headers.containsKey("Strict-Transport-Security")).isFalse();
    }

    @Test
    void attachesOwaspHeadersOnLocalWebFluxEndpoints() {
        MockServerHttpRequest request = MockServerHttpRequest
                .get("https://iam.example.com/internal/v1/gateway/delegation-jwks.json")
                .build();
        MockServerWebExchange exchange = MockServerWebExchange.from(request);
        WebFilterChain webChain = ex -> ex.getResponse().setComplete();

        filter.filter(exchange, webChain).block();

        HttpHeaders headers = exchange.getResponse().getHeaders();
        assertThat(headers.getFirst("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(headers.getFirst("X-Frame-Options")).isEqualTo("DENY");
        assertThat(headers.getFirst("Referrer-Policy")).isEqualTo("no-referrer");
        assertThat(headers.getFirst("Strict-Transport-Security")).isEqualTo("max-age=31536000; includeSubDomains");
    }
}
