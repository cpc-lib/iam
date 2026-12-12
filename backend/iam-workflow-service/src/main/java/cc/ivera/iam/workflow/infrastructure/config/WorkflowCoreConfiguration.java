package cc.ivera.iam.workflow.infrastructure.config;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.common.core.id.TimeOrderedPositiveIdGenerator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * 工作流服务核心基础设施：时钟与 ID 生成器。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.workflow", name = "enabled", havingValue = "true")
public class WorkflowCoreConfiguration {

    @Bean
    public Clock workflowClock() {
        return Clock.systemUTC();
    }

    @Bean
    public PositiveIdGenerator workflowIdGenerator(
            Clock workflowClock,
            @Value("${iam.workflow.node-id:1}") int nodeId) {
        return TimeOrderedPositiveIdGenerator.tolerateClockDrift(workflowClock, nodeId);
    }
}
