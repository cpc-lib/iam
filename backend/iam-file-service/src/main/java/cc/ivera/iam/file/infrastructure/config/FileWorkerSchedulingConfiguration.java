package cc.ivera.iam.file.infrastructure.config;

import cc.ivera.iam.file.application.service.FileScanningUseCase;
import cc.ivera.iam.file.application.service.PurgeReconcileUseCase;
import cc.ivera.iam.file.application.service.QuotaReconcileUseCase;
import cc.ivera.iam.file.application.service.UploadSessionReaperUseCase;
import cc.ivera.iam.file.infrastructure.persistence.mapper.FilePersistenceMapper;
import cc.ivera.iam.file.infrastructure.worker.ScheduledFileScanPoller;
import cc.ivera.iam.file.infrastructure.worker.ScheduledPurgeReconciler;
import cc.ivera.iam.file.infrastructure.worker.ScheduledQuotaReconciler;
import cc.ivera.iam.file.infrastructure.worker.ScheduledUploadSessionReaper;
import cc.ivera.iam.lock.DistributedLockPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

/**
 * Registers the in-process scheduled workers, following the outbox starter precedent.
 * Scheduling itself is enabled whenever the file module is enabled; each poller bean is
 * independently toggleable, so no @Scheduled method exists for a disabled worker.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(prefix = "iam.file", name = "enabled", havingValue = "true")
public class FileWorkerSchedulingConfiguration {

    @Bean
    @ConditionalOnProperty(prefix = "iam.file.scan", name = "enabled", havingValue = "true")
    public ScheduledFileScanPoller scheduledFileScanPoller(
            FileScanningUseCase fileScanningUseCase,
            FileWorkerProperties properties,
            ObjectProvider<DistributedLockPort> distributedLockProvider) {
        return new ScheduledFileScanPoller(
                fileScanningUseCase,
                properties.getScan().getClaimBatchSize(),
                distributedLockProvider == null ? null : distributedLockProvider.getIfAvailable());
    }

    @Bean
    @ConditionalOnProperty(prefix = "iam.file.reaper", name = "enabled", havingValue = "true")
    public ScheduledUploadSessionReaper scheduledUploadSessionReaper(
            UploadSessionReaperUseCase uploadSessionReaperUseCase,
            FileWorkerProperties properties,
            ObjectProvider<DistributedLockPort> distributedLockProvider,
            ObjectProvider<FilePersistenceMapper> persistenceMapperProvider,
            @Qualifier("fileClock") ObjectProvider<Clock> clockProvider) {
        return new ScheduledUploadSessionReaper(
                uploadSessionReaperUseCase,
                properties.getReaper().getBatchSize(),
                distributedLockProvider == null ? null : distributedLockProvider.getIfAvailable(),
                persistenceMapperProvider == null ? null : persistenceMapperProvider.getIfAvailable(),
                clockProvider == null ? Clock.systemUTC() : clockProvider.getIfAvailable(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnProperty(prefix = "iam.file.quota-reconcile", name = "enabled", havingValue = "true")
    public ScheduledQuotaReconciler scheduledQuotaReconciler(
            QuotaReconcileUseCase quotaReconcileUseCase,
            ObjectProvider<DistributedLockPort> distributedLockProvider) {
        return new ScheduledQuotaReconciler(
                quotaReconcileUseCase,
                distributedLockProvider == null ? null : distributedLockProvider.getIfAvailable());
    }

    @Bean
    @ConditionalOnProperty(prefix = "iam.file.purge", name = "enabled", havingValue = "true")
    public ScheduledPurgeReconciler scheduledPurgeReconciler(
            PurgeReconcileUseCase purgeReconcileUseCase,
            FileWorkerProperties properties,
            ObjectProvider<DistributedLockPort> distributedLockProvider) {
        return new ScheduledPurgeReconciler(
                purgeReconcileUseCase,
                properties.getPurge().getBatchSize(),
                distributedLockProvider == null ? null : distributedLockProvider.getIfAvailable());
    }
}
