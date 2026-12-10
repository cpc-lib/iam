package com.enterprise.iam.lock.autoconfigure;

import com.enterprise.iam.lock.DistributedLockPort;
import com.enterprise.iam.lock.InMemoryDistributedLockAdapter;
import com.enterprise.iam.lock.RedisDistributedLockAdapter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Auto-configures {@link DistributedLockPort}: prefers {@link RedisDistributedLockAdapter}
 * whenever {@link StringRedisTemplate} is present, with {@link InMemoryDistributedLockAdapter}
 * fallback for single-node dev and test contexts (DEF-081).
 */
@AutoConfiguration
public class IamDistributedLockAutoConfiguration {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(StringRedisTemplate.class)
    static class RedisLockConfiguration {

        @Bean
        @ConditionalOnBean(StringRedisTemplate.class)
        @ConditionalOnMissingBean(DistributedLockPort.class)
        public DistributedLockPort redisDistributedLockPort(StringRedisTemplate redisTemplate) {
            return new RedisDistributedLockAdapter(redisTemplate);
        }
    }

    @Bean
    @ConditionalOnMissingBean(DistributedLockPort.class)
    public DistributedLockPort inMemoryDistributedLockPort() {
        return new InMemoryDistributedLockAdapter();
    }
}
