package cc.ivera.iam.idempotency;

import cc.ivera.iam.idempotency.mapper.IdempotencyPersistenceMapper;
import cc.ivera.iam.lock.DistributedLockPort;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;

/**
 * 幂等过滤器自动装配。{@code iam.idempotency.enabled=true} 时生效，
 * 受保护路径由 {@code iam.idempotency.paths} 显式声明（Ant 模式）。
 */
@AutoConfiguration
@EnableConfigurationProperties(IdempotencyProperties.class)
@ConditionalOnProperty(prefix = "iam.idempotency", name = "enabled", havingValue = "true")
public class IdempotencyAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "iam.idempotency", name = "store", havingValue = "jdbc")
    @MapperScan(basePackageClasses = IdempotencyPersistenceMapper.class)
    static class JdbcMapperConfiguration {
    }

    /**
     * Redis store wiring is isolated so that the optional
     * spring-data-redis classes are only introspected when present
     * (class-level condition is evaluated from ASM metadata).
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(StringRedisTemplate.class)
    @ConditionalOnProperty(prefix = "iam.idempotency", name = "store", havingValue = "redis")
    static class RedisStoreConfiguration {

        @Bean
        @ConditionalOnMissingBean(ReplayIdempotencyStore.class)
        ReplayIdempotencyStore redisReplayIdempotencyStore(
                StringRedisTemplate redisTemplate,
                IdempotencyProperties properties) {
            return new RedisReplayIdempotencyStore(redisTemplate, properties.getTtl());
        }
    }

    @Bean
    @ConditionalOnMissingBean(ReplayIdempotencyStore.class)
    @ConditionalOnProperty(prefix = "iam.idempotency", name = "store",
            havingValue = "memory", matchIfMissing = true)
    public ReplayIdempotencyStore inMemoryReplayIdempotencyStore(IdempotencyProperties properties) {
        return new InMemoryReplayIdempotencyStore(properties.getTtl());
    }

    @Bean
    @ConditionalOnMissingBean(ReplayIdempotencyStore.class)
    @ConditionalOnProperty(prefix = "iam.idempotency", name = "store", havingValue = "jdbc")
    public ReplayIdempotencyStore jdbcReplayIdempotencyStore(
            IdempotencyPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            IdempotencyProperties properties) {
        return new JdbcReplayIdempotencyStore(
                mapper, transactionManager, properties.getTtl());
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "iam.idempotency", name = "store", havingValue = "jdbc")
    @ConditionalOnProperty(prefix = "iam.idempotency", name = "cleanup-enabled", havingValue = "true", matchIfMissing = true)
    @EnableScheduling
    static class JdbcCleanupConfiguration {

        @Bean
        @ConditionalOnMissingBean(ScheduledIdempotencyCleanupTask.class)
        ScheduledIdempotencyCleanupTask scheduledIdempotencyCleanupTask(
                IdempotencyPersistenceMapper mapper,
                PlatformTransactionManager transactionManager,
                IdempotencyProperties properties,
                ObjectProvider<DistributedLockPort> distributedLockProvider,
                @Value("${spring.application.name:iam-service}") String serviceName) {
            return new ScheduledIdempotencyCleanupTask(
                    mapper,
                    transactionManager,
                    Clock.systemUTC(),
                    properties.getCleanupBatchSize(),
                    properties.getCleanupMaxBatchesPerTick(),
                    distributedLockProvider == null ? null : distributedLockProvider.getIfAvailable(),
                    serviceName);
        }
    }

    @Bean
    public FilterRegistrationBean<IdempotentRequestFilter> idempotencyFilterRegistration(
            IdempotencyProperties properties, ReplayIdempotencyStore store) {
        IdempotentRequestFilter filter =
                new IdempotentRequestFilter(properties, store, Clock.systemUTC());
        FilterRegistrationBean<IdempotentRequestFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 30);
        registration.setName("idempotencyFilter");
        return registration;
    }
}
