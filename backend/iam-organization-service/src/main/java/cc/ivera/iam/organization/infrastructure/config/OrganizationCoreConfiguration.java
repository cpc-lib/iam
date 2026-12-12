package cc.ivera.iam.organization.infrastructure.config;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.common.core.id.TimeOrderedPositiveIdGenerator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * 组织服务核心基础设施：时钟与 ID 生成器。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.organization", name = "enabled", havingValue = "true")
public class OrganizationCoreConfiguration {

    @Bean
    public Clock organizationClock() {
        return Clock.systemUTC();
    }

    @Bean
    public PositiveIdGenerator positiveIdGenerator(
            Clock organizationClock,
            @Value("${iam.organization.node-id:1}") int nodeId) {
        return new TimeOrderedPositiveIdGenerator(organizationClock, nodeId);
    }
}
