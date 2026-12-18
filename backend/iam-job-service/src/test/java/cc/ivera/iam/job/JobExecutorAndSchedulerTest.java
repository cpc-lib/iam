package cc.ivera.iam.job;

import cc.ivera.iam.job.application.executor.OrphanSessionReconcileJobExecutor;
import cc.ivera.iam.job.application.executor.ShareExpirationReconcileJobExecutor;
import cc.ivera.iam.job.application.executor.StorageQuotaAuditJobExecutor;
import cc.ivera.iam.job.application.port.out.DownstreamReconciliationClient;
import cc.ivera.iam.job.application.port.out.JobDefinitionRepository;
import cc.ivera.iam.job.application.port.out.JobExecutionLogRepository;
import cc.ivera.iam.job.application.service.TriggerJobUseCase;
import cc.ivera.iam.job.domain.model.JobDefinition;
import cc.ivera.iam.job.domain.model.JobExecutionLog;
import cc.ivera.iam.job.domain.model.JobExecutionResult;
import cc.ivera.iam.job.domain.model.JobStatus;
import cc.ivera.iam.job.infrastructure.config.ScheduledJobDispatcher;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression tests for real downstream reconciliation executors and cron dispatcher (DEF-079).
 */
class JobExecutorAndSchedulerTest {

    @Test
    void executorsFailClosedWhenDownstreamNotConfiguredAndDelegateWhenWired() {
        assertThat(new ShareExpirationReconcileJobExecutor().execute().errorMessage())
                .contains("IAM_JOB_DOWNSTREAM_NOT_CONFIGURED");
        assertThat(new OrphanSessionReconcileJobExecutor().execute().errorMessage())
                .contains("IAM_JOB_DOWNSTREAM_NOT_CONFIGURED");
        assertThat(new StorageQuotaAuditJobExecutor().execute().errorMessage())
                .contains("IAM_JOB_DOWNSTREAM_NOT_CONFIGURED");

        DownstreamReconciliationClient client = Mockito.mock(DownstreamReconciliationClient.class);
        when(client.reconcileExpiredShares()).thenReturn(JobExecutionResult.success(7, 7));
        when(client.reconcileOrphanSessions()).thenReturn(JobExecutionResult.success(4, 4));
        when(client.reconcileStorageQuotas()).thenReturn(JobExecutionResult.success(12, 2));

        assertThat(new ShareExpirationReconcileJobExecutor(client).execute())
                .isEqualTo(JobExecutionResult.success(7, 7));
        assertThat(new OrphanSessionReconcileJobExecutor(client).execute())
                .isEqualTo(JobExecutionResult.success(4, 4));
        assertThat(new StorageQuotaAuditJobExecutor(client).execute())
                .isEqualTo(JobExecutionResult.success(12, 2));
    }

    @Test
    void scheduledJobDispatcherTriggersDueActiveJobsAndSkipsPausedJobs() {
        Instant now = Instant.parse("2026-12-10T10:05:00Z");
        Clock fixedClock = Clock.fixed(now, ZoneOffset.UTC);

        JobDefinition activeDue = new JobDefinition(
                1L, ShareExpirationReconcileJobExecutor.JOB_CODE, "Share Expire", "desc",
                "0 */5 * * * ?", JobStatus.ACTIVE, now.minusSeconds(3600), now.minusSeconds(600));
        JobDefinition pausedJob = new JobDefinition(
                2L, OrphanSessionReconcileJobExecutor.JOB_CODE, "Orphan Session", "desc",
                "0 */5 * * * ?", JobStatus.PAUSED, now.minusSeconds(3600), now.minusSeconds(600));

        JobDefinitionRepository defRepo = Mockito.mock(JobDefinitionRepository.class);
        JobExecutionLogRepository logRepo = Mockito.mock(JobExecutionLogRepository.class);
        DownstreamReconciliationClient client = Mockito.mock(DownstreamReconciliationClient.class);
        when(defRepo.findAll()).thenReturn(List.of(activeDue, pausedJob));
        when(defRepo.findByJobCode(activeDue.getJobCode())).thenReturn(Optional.of(activeDue));
        when(client.reconcileExpiredShares()).thenReturn(JobExecutionResult.success(5, 5));

        TriggerJobUseCase triggerUseCase = new TriggerJobUseCase(
                defRepo,
                logRepo,
                List.of(new ShareExpirationReconcileJobExecutor(client), new OrphanSessionReconcileJobExecutor(client)),
                fixedClock);

        ScheduledJobDispatcher dispatcher = new ScheduledJobDispatcher(defRepo, triggerUseCase, fixedClock);
        int count = dispatcher.dispatchDueJobs();

        assertThat(count).isEqualTo(1);
        verify(client).reconcileExpiredShares();
        ArgumentCaptor<JobExecutionLog> logCaptor = ArgumentCaptor.forClass(JobExecutionLog.class);
        verify(logRepo).insert(logCaptor.capture());
        assertThat(logCaptor.getValue().getInitiatorTenantId()).isZero();
        // Second call within the same minute must not double-trigger
        assertThat(dispatcher.dispatchDueJobs()).isZero();
    }
}
