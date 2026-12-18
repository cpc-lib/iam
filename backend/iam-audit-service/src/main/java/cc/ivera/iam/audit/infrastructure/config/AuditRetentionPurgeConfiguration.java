package cc.ivera.iam.audit.infrastructure.config;

import cc.ivera.iam.audit.application.service.PurgeExpiredAuditLogsUseCase;
import cc.ivera.iam.audit.infrastructure.archive.AuditRetentionPurgeJob;
import cc.ivera.iam.lock.DistributedLockPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Wires the scheduled per-tenant retention purge (spec §14.2.7). Tenants
 * without a retention policy are never purged (Fail-Closed default).
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.audit", name = "enabled", havingValue = "true")
@EnableScheduling
public class AuditRetentionPurgeConfiguration {

    @Bean
    public AuditRetentionPurgeJob auditRetentionPurgeJob(
            PurgeExpiredAuditLogsUseCase purgeExpiredAuditLogsUseCase,
            ObjectProvider<DistributedLockPort> distributedLockProvider) {
        return new AuditRetentionPurgeJob(
                purgeExpiredAuditLogsUseCase,
                distributedLockProvider == null ? null : distributedLockProvider.getIfAvailable());
    }
}
