package cc.ivera.iam.authorization.infrastructure.config;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.authorization.domain.service.DefaultAuthorizationEngine;
import cc.ivera.iam.common.core.id.TimeOrderedPositiveIdGenerator;
import cc.ivera.iam.authorization.infrastructure.persistence.mapper.AuthorizationPolicyMapper;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * 授权服务核心基础设施：时钟、ID 生成器、授权决策引擎与 Mapper 扫描入口。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.authorization", name = "enabled", havingValue = "true")
@MapperScan(basePackageClasses = AuthorizationPolicyMapper.class)
public class AuthorizationCoreConfiguration {

    @Bean
    public Clock authorizationClock() {
        return Clock.systemUTC();
    }

    @Bean
    public PositiveIdGenerator positiveIdGenerator(
            Clock authorizationClock,
            @Value("${iam.authorization.node-id:2}") int nodeId) {
        return new TimeOrderedPositiveIdGenerator(authorizationClock, nodeId);
    }

    @Bean
    public DefaultAuthorizationEngine defaultAuthorizationEngine(
            Clock authorizationClock,
            PositiveIdGenerator idGenerator) {
        return new DefaultAuthorizationEngine(authorizationClock, idGenerator::nextId);
    }
}
