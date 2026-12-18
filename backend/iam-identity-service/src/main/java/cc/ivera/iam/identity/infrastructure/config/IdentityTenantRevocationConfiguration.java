package cc.ivera.iam.identity.infrastructure.config;

import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserSessionRevocationPort;
import cc.ivera.iam.identity.application.service.RetryPendingTenantSessionRevocationsUseCase;
import cc.ivera.iam.identity.infrastructure.worker.ScheduledTenantSessionRevocationRetrier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Background retry for whole-tenant session revocation (DEF-155). Scheduled by default because
 * a failed revocation directly weakens tenant-level incident containment; the poll interval is
 * long enough that it never interferes with test contexts.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class IdentityTenantRevocationConfiguration {

    @Bean
    @ConditionalOnProperty(
            prefix = "iam.identity.tenant-revocation",
            name = "enabled",
            havingValue = "true",
            matchIfMissing = true)
    public RetryPendingTenantSessionRevocationsUseCase retryPendingTenantSessionRevocationsUseCase(
            TenantRepository tenantRepository,
            UserSessionRevocationPort userSessionRevocationPort) {
        return new RetryPendingTenantSessionRevocationsUseCase(tenantRepository, userSessionRevocationPort);
    }

    @Bean
    @ConditionalOnProperty(
            prefix = "iam.identity.tenant-revocation",
            name = "enabled",
            havingValue = "true",
            matchIfMissing = true)
    public ScheduledTenantSessionRevocationRetrier scheduledTenantSessionRevocationRetrier(
            RetryPendingTenantSessionRevocationsUseCase retryPendingTenantSessionRevocationsUseCase,
            @Value("${iam.identity.tenant-revocation.batch-size:50}") int batchSize) {
        return new ScheduledTenantSessionRevocationRetrier(retryPendingTenantSessionRevocationsUseCase, batchSize);
    }
}
