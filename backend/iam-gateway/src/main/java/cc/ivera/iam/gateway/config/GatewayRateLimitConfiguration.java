package cc.ivera.iam.gateway.config;

import cc.ivera.iam.gateway.security.TenantRateLimitGlobalFilter;
import io.netty.util.NetUtil;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * DEF-036 / DEF-050 / DEF-126: bounds credential-stuffing against the public
 * authentication routes. Uses the shared Redis token bucket (Fail-Closed on Redis
 * errors) so every gateway replica enforces the same per-client budget.
 * {@code X-Forwarded-For} is only honoured when the direct peer belongs to the
 * configured trusted proxy networks, walking right-to-left to select the rightmost
 * untrusted client IP and defeat leftmost-IP spoofing.
 */
@Configuration(proxyBeanMethods = false)
public class GatewayRateLimitConfiguration {

    private static final String UNKNOWN_KEY = "unknown";
    private static final String FORWARDED_FOR_HEADER = "X-Forwarded-For";

    @Bean
    @Primary
    public RedisRateLimiter loginRedisRateLimiter(
            @Value("${iam.gateway.login-rate-limit.replenish-rate:5}") int replenishRate,
            @Value("${iam.gateway.login-rate-limit.burst-capacity:10}") int burstCapacity) {
        return new RedisRateLimiter(replenishRate, burstCapacity, 1) {
            @Override
            public Mono<Response> isAllowed(String routeId, String id) {
                return super.isAllowed(routeId, id)
                        .onErrorResume(ex -> Mono.just(new Response(false, Map.of("X-RateLimit-Reason", "REDIS_UNAVAILABLE"))));
            }
        };
    }

    @Bean
    @Primary
    public KeyResolver loginRateLimitKeyResolver(
            @Value("${iam.gateway.login-rate-limit.trusted-proxies:}") String trustedProxies) {
        List<CidrBlock> trustedNetworks = parseTrustedNetworks(trustedProxies);
        return exchange -> Mono.just(resolveClientKey(exchange, trustedNetworks));
    }

    /**
     * DEF-170 ①: Per-tenant Redis token bucket (Fail-Closed on Redis outage) protecting all
     * authenticated gateway routes from noisy-neighbor traffic spikes.
     */
    @Bean
    @ConditionalOnProperty(prefix = "iam.gateway.tenant-rate-limit", name = "enabled", havingValue = "true")
    public RedisRateLimiter tenantRedisRateLimiter(
            @Value("${iam.gateway.tenant-rate-limit.replenish-rate:100}") int replenishRate,
            @Value("${iam.gateway.tenant-rate-limit.burst-capacity:200}") int burstCapacity) {
        return new RedisRateLimiter(replenishRate, burstCapacity, 1) {
            @Override
            public Mono<Response> isAllowed(String routeId, String id) {
                return super.isAllowed(routeId, id)
                        .onErrorResume(ex -> Mono.just(new Response(false, Map.of("X-RateLimit-Reason", "REDIS_UNAVAILABLE"))));
            }
        };
    }

    @Bean
    @ConditionalOnProperty(prefix = "iam.gateway.tenant-rate-limit", name = "enabled", havingValue = "true")
    public TenantRateLimitGlobalFilter tenantRateLimitGlobalFilter(
            @Qualifier("tenantRedisRateLimiter") RedisRateLimiter tenantRedisRateLimiter) {
        return new TenantRateLimitGlobalFilter(tenantRedisRateLimiter);
    }

    private static String resolveClientKey(
            ServerWebExchange exchange, List<CidrBlock> trustedNetworks) {
        InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
        if (remote == null || remote.getAddress() == null) {
            return UNKNOWN_KEY;
        }
        byte[] remoteBytes = remote.getAddress().getAddress();
        if (isTrusted(remoteBytes, trustedNetworks)) {
            String forwarded = rightmostUntrustedForwardedFor(exchange, trustedNetworks);
            if (forwarded != null) {
                return forwarded;
            }
        }
        return remote.getAddress().getHostAddress();
    }

    private static String rightmostUntrustedForwardedFor(
            ServerWebExchange exchange, List<CidrBlock> trustedNetworks) {
        List<String> headerValues = exchange.getRequest().getHeaders().get(FORWARDED_FOR_HEADER);
        if (headerValues == null || headerValues.isEmpty()) {
            return null;
        }
        List<String> hops = new ArrayList<>();
        for (String header : headerValues) {
            if (header == null || header.isBlank()) {
                continue;
            }
            for (String part : header.split(",")) {
                String trimmed = part.trim();
                if (!trimmed.isEmpty()) {
                    hops.add(trimmed);
                }
            }
        }
        for (int i = hops.size() - 1; i >= 0; i--) {
            String candidate = hops.get(i);
            if (candidate.startsWith("[") && candidate.endsWith("]")) {
                candidate = candidate.substring(1, candidate.length() - 1);
            }
            byte[] parsed = parseLiteralIp(candidate);
            if (parsed == null) {
                // Malformed hop in chain: fail closed back to socket address.
                return null;
            }
            if (!isTrusted(parsed, trustedNetworks)) {
                return candidate;
            }
        }
        return null;
    }

    private static boolean isTrusted(byte[] address, List<CidrBlock> trustedNetworks) {
        for (CidrBlock network : trustedNetworks) {
            if (network.matches(address)) {
                return true;
            }
        }
        return false;
    }

    private static List<CidrBlock> parseTrustedNetworks(String configured) {
        List<CidrBlock> networks = new ArrayList<>();
        if (configured == null || configured.isBlank()) {
            return networks;
        }
        for (String token : configured.split(",")) {
            String entry = token.trim();
            if (entry.isEmpty()) {
                continue;
            }
            String addressPart = entry;
            int prefixLength = -1;
            int slash = entry.indexOf('/');
            if (slash >= 0) {
                addressPart = entry.substring(0, slash);
                try {
                    prefixLength = Integer.parseInt(entry.substring(slash + 1));
                } catch (NumberFormatException ignored) {
                    continue;
                }
            }
            byte[] networkAddress = parseLiteralIp(addressPart);
            if (networkAddress == null) {
                continue;
            }
            int maxBits = networkAddress.length * 8;
            int resolvedPrefix = prefixLength < 0 ? maxBits : prefixLength;
            if (resolvedPrefix < 0 || resolvedPrefix > maxBits) {
                continue;
            }
            networks.add(new CidrBlock(networkAddress, resolvedPrefix));
        }
        return networks;
    }

    /**
     * Pure in-memory IPv4/IPv6 literal parsing via Netty {@link NetUtil} (DEF-111):
     * never triggers blocking OS DNS lookups on Reactor Netty event-loop threads.
     */
    private static byte[] parseLiteralIp(String value) {
        if (value == null || value.isBlank() || value.length() > 45) {
            return null;
        }
        return NetUtil.createByteArrayFromIpAddressString(value.trim());
    }

    private record CidrBlock(byte[] network, int prefixLength) {

        boolean matches(byte[] address) {
            if (address.length != network.length) {
                return false;
            }
            int fullBytes = prefixLength / 8;
            for (int i = 0; i < fullBytes; i++) {
                if (address[i] != network[i]) {
                    return false;
                }
            }
            int remainingBits = prefixLength % 8;
            if (remainingBits == 0) {
                return true;
            }
            int mask = 0xFF << (8 - remainingBits);
            return (address[fullBytes] & mask) == (network[fullBytes] & mask);
        }
    }
}
