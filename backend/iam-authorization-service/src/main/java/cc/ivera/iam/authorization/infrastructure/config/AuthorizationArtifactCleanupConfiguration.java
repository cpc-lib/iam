package cc.ivera.iam.authorization.infrastructure.config;

import cc.ivera.iam.authorization.infrastructure.persistence.ScheduledAuthorizationArtifactCleanupTask;
import cc.ivera.iam.authorization.infrastructure.persistence.mapper.AuthorizationArtifactMapper;
import cc.ivera.iam.lock.DistributedLockPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;

/**
 * 授权投影制品过期清理任务装配（SPEC 45 制品生命周期）。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.authorization.artifact-cleanup", name = "enabled", havingValue = "true")
@EnableScheduling
public class AuthorizationArtifactCleanupConfiguration {

    @Bean
    public ScheduledAuthorizationArtifactCleanupTask scheduledAuthorizationArtifactCleanupTask(
            AuthorizationArtifactMapper mapper,
            PlatformTransactionManager transactionManager,
            Clock authorizationClock,
            ObjectProvider<DistributedLockPort> distributedLockProvider,
            @Value("${iam.authorization.artifact-cleanup.batch-size:1000}") int batchSize,
            @Value("${iam.authorization.artifact-cleanup.max-batches-per-table:10}") int maxBatchesPerTable) {
        return new ScheduledAuthorizationArtifactCleanupTask(
                mapper,
                transactionManager,
                authorizationClock,
                batchSize,
                maxBatchesPerTable,
                distributedLockProvider == null ? null : distributedLockProvider.getIfAvailable());
    }
}
