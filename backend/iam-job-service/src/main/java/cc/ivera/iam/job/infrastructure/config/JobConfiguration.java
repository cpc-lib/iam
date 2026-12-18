package cc.ivera.iam.job.infrastructure.config;

import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.common.core.id.TimeOrderedPositiveIdGenerator;
import cc.ivera.iam.job.application.executor.OrphanSessionReconcileJobExecutor;
import cc.ivera.iam.job.application.executor.ShareExpirationReconcileJobExecutor;
import cc.ivera.iam.job.application.executor.StorageQuotaAuditJobExecutor;
import cc.ivera.iam.job.application.port.out.DownstreamReconciliationClient;
import cc.ivera.iam.job.application.port.out.JobDefinitionRepository;
import cc.ivera.iam.job.application.port.out.JobExecutionLogRepository;
import cc.ivera.iam.job.application.port.out.JobExecutor;
import cc.ivera.iam.job.application.service.ListJobExecutionsUseCase;
import cc.ivera.iam.job.application.service.ListJobsUseCase;
import cc.ivera.iam.job.application.service.PauseJobUseCase;
import cc.ivera.iam.job.application.service.ResumeJobUseCase;
import cc.ivera.iam.job.application.service.TriggerJobUseCase;
import cc.ivera.iam.job.infrastructure.client.HttpDownstreamReconciliationAdapter;
import cc.ivera.iam.job.infrastructure.persistence.JdbcJobDefinitionRepository;
import cc.ivera.iam.job.infrastructure.persistence.JdbcJobExecutionLogRepository;
import cc.ivera.iam.job.infrastructure.persistence.ScheduledJobExecutionCleanupTask;
import cc.ivera.iam.job.infrastructure.persistence.mapper.JobPersistenceMapper;
import cc.ivera.iam.lock.DistributedLockPort;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;
import java.time.Duration;
import java.util.List;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.job", name = "enabled", havingValue = "true")
@MapperScan(basePackageClasses = JobPersistenceMapper.class)
public class JobConfiguration {

    @Bean
    public Clock jobClock() {
        return Clock.systemUTC();
    }

    @Bean
    @ConditionalOnMissingBean
    public PositiveIdGenerator jobPositiveIdGenerator(
            Clock jobClock,
            @Value("${iam.job.node-id:7}") int nodeId) {
        return new TimeOrderedPositiveIdGenerator(jobClock, nodeId);
    }

    @Bean
    public JobDefinitionRepository jobDefinitionRepository(JobPersistenceMapper mapper) {
        return new JdbcJobDefinitionRepository(mapper);
    }

    @Bean
    public JobExecutionLogRepository jobExecutionLogRepository(JobPersistenceMapper mapper) {
        return new JdbcJobExecutionLogRepository(mapper);
    }

    @Bean
    @ConditionalOnMissingBean
    public DownstreamReconciliationClient downstreamReconciliationClient(
            @Value("${iam.job.downstream.sharing-base-url:${IAM_SHARING_BASE_URL:}}") String sharingBaseUrl,
            @Value("${iam.job.downstream.auth-base-url:${IAM_AUTH_BASE_URL:}}") String authBaseUrl,
            @Value("${iam.job.downstream.file-base-url:${IAM_FILE_BASE_URL:}}") String fileBaseUrl) {
        return new HttpDownstreamReconciliationAdapter(sharingBaseUrl, authBaseUrl, fileBaseUrl);
    }

    @Bean
    public ShareExpirationReconcileJobExecutor shareExpirationReconcileJobExecutor(
            DownstreamReconciliationClient downstreamReconciliationClient) {
        return new ShareExpirationReconcileJobExecutor(downstreamReconciliationClient);
    }

    @Bean
    public OrphanSessionReconcileJobExecutor orphanSessionReconcileJobExecutor(
            DownstreamReconciliationClient downstreamReconciliationClient) {
        return new OrphanSessionReconcileJobExecutor(downstreamReconciliationClient);
    }

    @Bean
    public StorageQuotaAuditJobExecutor storageQuotaAuditJobExecutor(
            DownstreamReconciliationClient downstreamReconciliationClient) {
        return new StorageQuotaAuditJobExecutor(downstreamReconciliationClient);
    }

    @Bean
    public ListJobsUseCase listJobsUseCase(JobDefinitionRepository jobDefinitionRepository) {
        return new ListJobsUseCase(jobDefinitionRepository);
    }

    @Bean
    public ListJobExecutionsUseCase listJobExecutionsUseCase(JobExecutionLogRepository jobExecutionLogRepository) {
        return new ListJobExecutionsUseCase(jobExecutionLogRepository);
    }

    @Bean
    public TriggerJobUseCase triggerJobUseCase(
            JobDefinitionRepository jobDefinitionRepository,
            JobExecutionLogRepository jobExecutionLogRepository,
            List<JobExecutor> executors,
            Clock jobClock,
            ObjectProvider<DistributedLockPort> distributedLockProvider,
            @Value("${iam.job.node-id:7}") long nodeId,
            ObjectProvider<AuditEventRecorder> auditEventRecorderProvider) {
        return new TriggerJobUseCase(
                jobDefinitionRepository,
                jobExecutionLogRepository,
                executors,
                jobClock,
                distributedLockProvider == null ? null : distributedLockProvider.getIfAvailable(),
                nodeId,
                auditEventRecorderProvider == null ? null : auditEventRecorderProvider.getIfAvailable());
    }

    @Bean
    public PauseJobUseCase pauseJobUseCase(JobDefinitionRepository jobDefinitionRepository, Clock jobClock) {
        return new PauseJobUseCase(jobDefinitionRepository, jobClock);
    }

    @Bean
    public ResumeJobUseCase resumeJobUseCase(JobDefinitionRepository jobDefinitionRepository, Clock jobClock) {
        return new ResumeJobUseCase(jobDefinitionRepository, jobClock);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "iam.job.scheduler", name = "enabled", havingValue = "true")
    @EnableScheduling
    static class JobSchedulerConfiguration {

        @Bean
        public ScheduledJobDispatcher scheduledJobDispatcher(
                JobDefinitionRepository jobDefinitionRepository,
                TriggerJobUseCase triggerJobUseCase,
                Clock jobClock,
                ObjectProvider<DistributedLockPort> distributedLockProvider,
                JobExecutionLogRepository jobExecutionLogRepository) {
            return new ScheduledJobDispatcher(
                    jobDefinitionRepository,
                    triggerJobUseCase,
                    jobClock,
                    distributedLockProvider == null ? null : distributedLockProvider.getIfAvailable(),
                    jobExecutionLogRepository);
        }

        @Bean
        public ScheduledJobExecutionCleanupTask scheduledJobExecutionCleanupTask(
                JobPersistenceMapper mapper,
                ObjectProvider<DistributedLockPort> distributedLockProvider,
                Clock jobClock,
                @Value("${iam.job.execution-log.retention-days:30}") long retentionDays,
                @Value("${iam.job.execution-log.cleanup-batch-size:500}") int batchSize,
                @Value("${iam.job.execution-log.cleanup-max-batches:20}") int maxBatches) {
            return new ScheduledJobExecutionCleanupTask(
                    mapper,
                    distributedLockProvider == null ? null : distributedLockProvider.getIfAvailable(),
                    jobClock,
                    Duration.ofDays(Math.max(1, retentionDays)),
                    batchSize,
                    maxBatches);
        }
    }
}
