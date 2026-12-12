package cc.ivera.iam.gateway.config;

import cc.ivera.iam.common.security.access.AccessTokenDecoder;
import cc.ivera.iam.common.security.access.AccessTokenJwkSetLoader;
import cc.ivera.iam.common.security.access.AccessTokenPolicy;
import cc.ivera.iam.common.security.access.AccessTokenPublicKeyResolver;
import cc.ivera.iam.common.security.access.Es256AccessTokenDecoder;
import cc.ivera.iam.common.security.access.RefreshingJwkSetAccessTokenPublicKeyResolver;
import cc.ivera.iam.gateway.delegation.DownstreamRouteAudienceRegistry;
import cc.ivera.iam.gateway.delegation.GatewayDelegationFilter;
import cc.ivera.iam.gateway.security.DefaultGatewayRequestIdResolver;
import cc.ivera.iam.gateway.security.ExternalIdentityHeaderSanitizingFilter;
import cc.ivera.iam.gateway.security.AuthoritativeReactiveSessionStateVerifier;
import cc.ivera.iam.gateway.security.GatewayAccessAuthenticationFilter;
import cc.ivera.iam.gateway.security.GatewayRequestIdResolver;
import cc.ivera.iam.gateway.security.ReactiveSessionStateVerifier;
import cc.ivera.iam.gateway.security.ReactiveSessionSnapshotReader;
import cc.ivera.iam.gateway.security.RedisReactiveSessionSnapshotReader;
import cc.ivera.iam.gateway.security.jwks.AllowlistedHttpsAccessTokenJwkSetLoader;
import cc.ivera.iam.gateway.security.jwks.JavaHttpClientJwksTransport;
import cc.ivera.iam.gateway.security.jwks.JwksDnsResolver;
import cc.ivera.iam.gateway.security.jwks.JwksHttpTransport;
import cc.ivera.iam.gateway.security.jwks.PlainHttpAccessTokenJwkSetLoader;
import cc.ivera.iam.gateway.security.jwks.SystemJwksDnsResolver;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(
        prefix = "iam.gateway.access-authentication",
        name = "enabled",
        havingValue = "true")
@EnableConfigurationProperties(GatewayAccessAuthenticationProperties.class)
public class GatewayAccessAuthenticationConfiguration {

    @Bean("iamGatewayAccessTokenClock")
    @ConditionalOnMissingBean(name = "iamGatewayAccessTokenClock")
    Clock iamGatewayAccessTokenClock() {
        return Clock.systemUTC();
    }

    @Bean
    @ConditionalOnMissingBean
    JwksDnsResolver jwksDnsResolver() {
        return new SystemJwksDnsResolver();
    }

    @Bean
    @ConditionalOnMissingBean
    JwksHttpTransport jwksHttpTransport(
            GatewayAccessAuthenticationProperties properties) {
        properties.validateEnabledConfiguration();
        return new JavaHttpClientJwksTransport(properties.getJwksConnectTimeout());
    }

    @Bean
    @ConditionalOnMissingBean({
            AccessTokenPublicKeyResolver.class,
            AccessTokenJwkSetLoader.class})
    AccessTokenJwkSetLoader accessTokenJwkSetLoader(
            JwksDnsResolver dnsResolver,
            JwksHttpTransport transport,
            GatewayAccessAuthenticationProperties properties) {
        properties.validateJwksTransportConfiguration();
        if (properties.isJwksAllowHttp()) {
            return new PlainHttpAccessTokenJwkSetLoader(
                    properties.getJwksUri(),
                    properties.getJwksAllowedHosts(),
                    transport,
                    properties.getJwksRequestTimeout());
        }
        return new AllowlistedHttpsAccessTokenJwkSetLoader(
                properties.getJwksUri(),
                properties.getJwksAllowedHosts(),
                dnsResolver,
                transport,
                properties.getJwksRequestTimeout());
    }

    @Bean
    @ConditionalOnBean(AccessTokenJwkSetLoader.class)
    @ConditionalOnMissingBean(AccessTokenPublicKeyResolver.class)
    AccessTokenPublicKeyResolver accessTokenPublicKeyResolver(
            AccessTokenJwkSetLoader loader,
            @Qualifier("iamGatewayAccessTokenClock") Clock clock,
            GatewayAccessAuthenticationProperties properties) {
        properties.validateEnabledConfiguration();
        return new RefreshingJwkSetAccessTokenPublicKeyResolver(
                loader,
                clock,
                properties.getJwksCacheTtl(),
                properties.getUnknownKeyTtl(),
                properties.getUnknownKeyRefreshMinimumInterval());
    }

    @Bean
    @ConditionalOnMissingBean
    AccessTokenPolicy accessTokenPolicy(
            @Qualifier("iamGatewayAccessTokenClock") Clock clock,
            GatewayAccessAuthenticationProperties properties) {
        properties.validateEnabledConfiguration();
        return new AccessTokenPolicy(
                clock,
                properties.getIssuer(),
                properties.getAudience(),
                properties.getMaximumTtl(),
                properties.getClockSkew());
    }

    @Bean
    @ConditionalOnMissingBean
    AccessTokenDecoder accessTokenDecoder(
            AccessTokenPublicKeyResolver keyResolver,
            AccessTokenPolicy policy) {
        return new Es256AccessTokenDecoder(keyResolver, policy);
    }

    @Bean
    @ConditionalOnMissingBean
    GatewayRequestIdResolver gatewayRequestIdResolver() {
        return new DefaultGatewayRequestIdResolver();
    }

    @Bean
    @ConditionalOnBean(ReactiveStringRedisTemplate.class)
    @ConditionalOnMissingBean(ReactiveSessionSnapshotReader.class)
    ReactiveSessionSnapshotReader reactiveSessionSnapshotReader(
            ReactiveStringRedisTemplate redisTemplate) {
        return new RedisReactiveSessionSnapshotReader(redisTemplate);
    }

    @Bean
    @ConditionalOnBean(ReactiveSessionSnapshotReader.class)
    @ConditionalOnMissingBean(ReactiveSessionStateVerifier.class)
    ReactiveSessionStateVerifier reactiveSessionStateVerifier(
            ReactiveSessionSnapshotReader reader,
            @Qualifier("iamGatewayAccessTokenClock") Clock clock) {
        return new AuthoritativeReactiveSessionStateVerifier(reader, clock);
    }

    @Bean
    @ConditionalOnMissingBean
    GatewayAccessAuthenticationFilter gatewayAccessAuthenticationFilter(
            DownstreamRouteAudienceRegistry routeRegistry,
            AccessTokenDecoder tokenDecoder,
            ReactiveSessionStateVerifier sessionVerifier,
            GatewayRequestIdResolver requestIdResolver,
            ExternalIdentityHeaderSanitizingFilter sanitizingFilter,
            GatewayDelegationFilter delegationFilter) {
        if (!(sanitizingFilter.getOrder() < GatewayAccessAuthenticationFilter.ORDER
                && GatewayAccessAuthenticationFilter.ORDER < delegationFilter.getOrder())) {
            throw new IllegalStateException(
                    "Gateway security filters must run sanitizer -> authentication -> delegation");
        }
        return new GatewayAccessAuthenticationFilter(
                routeRegistry, tokenDecoder, sessionVerifier, requestIdResolver);
    }
}
