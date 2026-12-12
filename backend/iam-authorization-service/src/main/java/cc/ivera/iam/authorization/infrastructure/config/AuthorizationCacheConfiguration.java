package cc.ivera.iam.authorization.infrastructure.config;

import cc.ivera.iam.authorization.application.port.out.AuthorizationFactRepository;
import cc.ivera.iam.authorization.application.port.out.AuthorizationPlanCache;
import cc.ivera.iam.authorization.domain.model.AuthorizationFacts;
import cc.ivera.iam.authorization.infrastructure.cache.CaffeineAuthorizationPlanCache;
import cc.ivera.iam.authorization.infrastructure.cache.CachingAuthorizationFactRepository;
import cc.ivera.iam.authorization.infrastructure.cache.CaffeineAuthorizationPlanCache.DecisionCacheKey;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.time.Duration;

/**
 * Optional L1/L2 Caffeine caches (spec 13). Both layers default OFF; L2 is a
 * {@link Primary} decorator around the JDBC fact repository, L1 is an
 * {@link AuthorizationPlanCache} consumed optionally by the check and replace
 * use cases.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.authorization", name = "enabled", havingValue = "true")
public class AuthorizationCacheConfiguration {

    @Bean
    @Primary
    @ConditionalOnProperty(
            prefix = "iam.authorization.cache.l2", name = "enabled", havingValue = "true")
    @ConditionalOnMissingBean(name = "cachedAuthorizationFactRepository")
    public CachingAuthorizationFactRepository cachedAuthorizationFactRepository(
            @Qualifier("authorizationFactRepository") AuthorizationFactRepository delegate,
            @Value("${iam.authorization.cache.l2.ttl:30s}") Duration ttl,
            @Value("${iam.authorization.cache.l2.max-size:50000}") int maxSize) {
        Cache<CachingAuthorizationFactRepository.FactCacheKey, AuthorizationFacts> cache =
                Caffeine.newBuilder()
                        .expireAfterWrite(ttl)
                        .maximumSize(maxSize)
                        .build();
        return new CachingAuthorizationFactRepository(delegate, cache);
    }

    @Bean
    @ConditionalOnMissingBean(AuthorizationPlanCache.class)
    @ConditionalOnProperty(
            prefix = "iam.authorization.cache.l1", name = "enabled", havingValue = "true")
    public AuthorizationPlanCache caffeineAuthorizationPlanCache(
            @Value("${iam.authorization.cache.l1.ttl:2s}") Duration ttl,
            @Value("${iam.authorization.cache.l1.max-size:10000}") int maxSize,
            ObjectProvider<CachingAuthorizationFactRepository> factsCache) {
        Cache<DecisionCacheKey, cc.ivera.iam.authorization.domain.model.AuthorizationResult> cache =
                Caffeine.newBuilder()
                        .expireAfterWrite(ttl)
                        .maximumSize(maxSize)
                        .build();
        return new CaffeineAuthorizationPlanCache(cache, factsCache.getIfAvailable());
    }

    /**
     * Eviction-only bridge when L2 facts cache is enabled without L1 decision cache (DEF-109),
     * ensuring all policy mutation use cases and share projection updates evict L2 on tenant writes.
     */
    @Bean
    @ConditionalOnMissingBean(AuthorizationPlanCache.class)
    @ConditionalOnBean(CachingAuthorizationFactRepository.class)
    public AuthorizationPlanCache l2OnlyEvictionBridge(CachingAuthorizationFactRepository factsCache) {
        return new AuthorizationPlanCache() {
            @Override
            public java.util.Optional<cc.ivera.iam.authorization.domain.model.AuthorizationResult> cachedDecision(
                    cc.ivera.iam.authorization.domain.model.AuthorizationRequest request) {
                return java.util.Optional.empty();
            }

            @Override
            public void storeDecision(
                    cc.ivera.iam.authorization.domain.model.AuthorizationRequest request,
                    cc.ivera.iam.authorization.domain.model.AuthorizationResult result) {
                // L1 disabled: do not cache decisions
            }

            @Override
            public void evictTenant(long tenantId) {
                factsCache.evictTenant(tenantId);
            }
        };
    }
}
