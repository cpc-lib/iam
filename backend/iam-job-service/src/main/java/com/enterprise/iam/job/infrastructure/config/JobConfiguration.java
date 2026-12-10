package com.enterprise.iam.job.infrastructure.config;

import com.enterprise.iam.job.application.executor.OrphanSessionReconcileJobExecutor;
import com.enterprise.iam.job.application.executor.ShareExpirationReconcileJobExecutor;
import com.enterprise.iam.job.application.executor.StorageQuotaAuditJobExecutor;
import com.enterprise.iam.job.application.port.out.DownstreamReconciliationClient;
import com.enterprise.iam.job.application.port.out.JobDefinitionRepository;
import com.enterprise.iam.job.application.port.out.JobExecutionLogRepository;
import com.enterprise.iam.job.application.port.out.JobExecutor;
import com.enterprise.iam.job.application.service.ListJobExecutionsUseCase;
import com.enterprise.iam.job.application.service.ListJobsUseCase;
import com.enterprise.iam.job.application.service.PauseJobUseCase;
import com.enterprise.iam.job.application.service.ResumeJobUseCase;
import com.enterprise.iam.job.application.service.TriggerJobUseCase;
import com.enterprise.iam.job.infrastructure.client.HttpDownstreamReconciliationAdapter;
import com.enterprise.iam.job.infrastructure.persistence.JdbcJobDefinitionRepository;
import com.enterprise.iam.job.infrastructure.persistence.JdbcJobExecutionLogRepository;
import com.enterprise.iam.job.infrastructure.persistence.mapper.JobPersistenceMapper;
import com.enterprise.iam.lock.DistributedLockPort;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;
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
            Clock jobClock) {
        return new TriggerJobUseCase(jobDefinitionRepository, jobExecutionLogRepository, executors, jobClock);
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
                ObjectProvider<DistributedLockPort> distributedLockProvider) {
            return new ScheduledJobDispatcher(
                    jobDefinitionRepository,
                    triggerJobUseCase,
                    jobClock,
                    distributedLockProvider == null ? null : distributedLockProvider.getIfAvailable());
        }
    }
}
