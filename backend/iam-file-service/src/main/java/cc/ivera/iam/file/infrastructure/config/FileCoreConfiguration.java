package cc.ivera.iam.file.infrastructure.config;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.common.core.id.TimeOrderedPositiveIdGenerator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.util.Objects;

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

    /**
     * Programmatic transaction boundary for splitting write paths that touch both the
     * global {@code iam_file_object} table (fixed ds0) and tenant-sharded tables (dsN).
     * Each {@code execute} block is an independent, single-shard local transaction
     * (§10.9.3); REQUIRES_NEW guarantees two consecutive blocks never share a transaction
     * even if the caller is itself transactional.
     */
    @Bean
    @ConditionalOnBean(PlatformTransactionManager.class)
    public TransactionTemplate fileTransactionTemplate(PlatformTransactionManager transactionManager) {
        TransactionTemplate template = new TransactionTemplate(
                Objects.requireNonNull(transactionManager, "transactionManager must not be null"));
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }
}
