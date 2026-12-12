package cc.ivera.iam.gateway.config;

import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import java.net.InetSocketAddress;

import static org.assertj.core.api.Assertions.assertThat;

class GatewayRateLimitConfigurationTest {

    private final GatewayRateLimitConfiguration configuration =
            new GatewayRateLimitConfiguration();

    @Test
    void forwardedForIsIgnoredWhenPeerIsNotATrustedProxy() {
        KeyResolver resolver = configuration.loginRateLimitKeyResolver("");
        MockServerWebExchange exchange = exchange("203.0.113.9", "198.51.100.7");

        assertThat(resolver.resolve(exchange).block()).isEqualTo("203.0.113.9");
    }

    @Test
    void forwardedForIsHonouredWhenPeerIsInsideTrustedProxyRange() {
        KeyResolver resolver = configuration.loginRateLimitKeyResolver("10.0.0.0/8");
        MockServerWebExchange exchange = exchange("10.1.2.3", "198.51.100.7, 10.0.0.1");

        assertThat(resolver.resolve(exchange).block()).isEqualTo("198.51.100.7");
    }

    @Test
    void spoofedLeftmostForwardedForIsIgnoredInFavorOfRightmostUntrustedClient() {
        KeyResolver resolver = configuration.loginRateLimitKeyResolver("10.0.0.0/8");
        MockServerWebExchange exchange = exchange("10.1.2.3", "1.2.3.4, 198.51.100.7, 10.0.0.1");

        assertThat(resolver.resolve(exchange).block()).isEqualTo("198.51.100.7");
    }

    @Test
    void invalidForwardedForFallsBackToProxyAddress() {
        KeyResolver resolver = configuration.loginRateLimitKeyResolver("10.0.0.0/8");
        MockServerWebExchange exchange = exchange("10.1.2.3", "not-an-ip");

        assertThat(resolver.resolve(exchange).block()).isEqualTo("10.1.2.3");
    }

    @Test
    void missingRemoteAddressUsesUnknownKey() {
        KeyResolver resolver = configuration.loginRateLimitKeyResolver("");
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/auth/login").build());

        assertThat(resolver.resolve(exchange).block()).isEqualTo("unknown");
    }

    private static MockServerWebExchange exchange(String remoteAddress, String forwardedFor) {
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/v1/auth/login")
                .remoteAddress(new InetSocketAddress(remoteAddress, 54321))
                .header("X-Forwarded-For", forwardedFor)
                .build();
        return MockServerWebExchange.from(request);
    }
}
