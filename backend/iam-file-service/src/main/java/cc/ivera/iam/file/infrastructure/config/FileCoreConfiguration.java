package cc.ivera.iam.file.infrastructure.config;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.common.core.id.TimeOrderedPositiveIdGenerator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * 文件服务核心基础设施：时钟、ID 生成器与 Worker 配置属性绑定。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.file", name = "enabled", havingValue = "true")
@EnableConfigurationProperties(FileWorkerProperties.class)
public class FileCoreConfiguration {

    @Bean
    public Clock fileClock() {
        return Clock.systemUTC();
    }

    @Bean
    public PositiveIdGenerator positiveIdGenerator(
            Clock fileClock,
            @Value("${iam.file.node-id:3}") int nodeId) {
        return new TimeOrderedPositiveIdGenerator(fileClock, nodeId);
    }
}
