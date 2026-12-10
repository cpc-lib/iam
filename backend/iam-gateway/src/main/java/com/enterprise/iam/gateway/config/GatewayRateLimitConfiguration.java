package com.enterprise.iam.gateway.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;

/**
 * DEF-036 / DEF-050: bounds credential-stuffing against the public
 * authentication routes. Uses the shared Redis token bucket so every gateway
 * replica enforces the same per-client budget. {@code X-Forwarded-For} is only
 * honoured when the direct peer belongs to the configured trusted proxy
 * networks; otherwise the socket address is authoritative.
 */
@Configuration(proxyBeanMethods = false)
public class GatewayRateLimitConfiguration {

    private static final String UNKNOWN_KEY = "unknown";
    private static final String FORWARDED_FOR_HEADER = "X-Forwarded-For";

    @Bean
    public RedisRateLimiter loginRedisRateLimiter(
            @Value("${iam.gateway.login-rate-limit.replenish-rate:5}") int replenishRate,
            @Value("${iam.gateway.login-rate-limit.burst-capacity:10}") int burstCapacity) {
        return new RedisRateLimiter(replenishRate, burstCapacity, 1);
    }

    @Bean
    public KeyResolver loginRateLimitKeyResolver(
            @Value("${iam.gateway.login-rate-limit.trusted-proxies:}") String trustedProxies) {
        List<CidrBlock> trustedNetworks = parseTrustedNetworks(trustedProxies);
        return exchange -> Mono.just(resolveClientKey(exchange, trustedNetworks));
    }

    private static String resolveClientKey(
            ServerWebExchange exchange, List<CidrBlock> trustedNetworks) {
        InetSocketAddress remote = exchange.getRequest().getRemoteAddress();
        if (remote == null || remote.getAddress() == null) {
            return UNKNOWN_KEY;
        }
        byte[] remoteBytes = remote.getAddress().getAddress();
        if (isTrusted(remoteBytes, trustedNetworks)) {
            String forwarded = firstForwardedFor(exchange);
            if (forwarded != null) {
                return forwarded;
            }
        }
        return remote.getAddress().getHostAddress();
    }

    private static String firstForwardedFor(ServerWebExchange exchange) {
        String header = exchange.getRequest().getHeaders().getFirst(FORWARDED_FOR_HEADER);
        if (header == null || header.isBlank()) {
            return null;
        }
        String first = header.split(",", 2)[0].trim();
        if (first.isEmpty() || first.length() > 45) {
            return null;
        }
        String candidate = first;
        if (candidate.startsWith("[") && candidate.endsWith("]")) {
            candidate = candidate.substring(1, candidate.length() - 1);
        }
        return parseLiteralIp(candidate) == null ? null : candidate;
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

    private static byte[] parseLiteralIp(String value) {
        if (value == null || value.isBlank() || value.length() > 45) {
            return null;
        }
        boolean ipv4 = value.matches("(\\d{1,3}\\.){3}\\d{1,3}");
        boolean ipv6 = value.indexOf(':') >= 0 && value.matches("[0-9A-Fa-f:.]+");
        if (!ipv4 && !ipv6) {
            return null;
        }
        try {
            return InetAddress.getByName(value).getAddress();
        } catch (UnknownHostException exception) {
            return null;
        }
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
