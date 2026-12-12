package cc.ivera.iam.workflow.infrastructure.config;

import cc.ivera.iam.lock.DistributedLockPort;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.workflow.application.port.out.WorkflowActionLogRepository;
import cc.ivera.iam.workflow.application.service.HandleApprovalTaskUseCase;
import cc.ivera.iam.workflow.infrastructure.nativeengine.NativeTaskTimeoutScanner;
import cc.ivera.iam.workflow.infrastructure.persistence.ScheduledWorkflowOutboxCleanupTask;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.WorkflowPersistenceMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * 工作流定时扫描任务装配：原生引擎超时扫描与回调发件箱清理。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.workflow", name = "enabled", havingValue = "true")
public class WorkflowSchedulingConfiguration {

    @Bean
    @ConditionalOnProperty(prefix = "iam.workflow", name = "engine", havingValue = "native")
    public NativeTaskTimeoutScanner nativeTaskTimeoutScanner(
            NativeEnginePersistenceMapper nativeMapper,
            HandleApprovalTaskUseCase handleApprovalTaskUseCase,
            WorkflowActionLogRepository actionLogRepository,
            PositiveIdGenerator idGenerator,
            Clock workflowClock,
            ObjectProvider<DistributedLockPort> distributedLockProvider) {
        return new NativeTaskTimeoutScanner(
                nativeMapper, handleApprovalTaskUseCase, actionLogRepository, idGenerator, workflowClock,
                distributedLockProvider == null ? null : distributedLockProvider.getIfAvailable());
    }

    @Bean
    @ConditionalOnProperty(
            prefix = "iam.workflow",
            name = "outbox-cleanup-enabled",
            havingValue = "true",
            matchIfMissing = true)
    public ScheduledWorkflowOutboxCleanupTask scheduledWorkflowOutboxCleanupTask(
            WorkflowPersistenceMapper mapper,
            ObjectProvider<DistributedLockPort> distributedLockProvider,
            Clock workflowClock,
            @Value("${iam.workflow.outbox-cleanup-retention-days:7}") long retentionDays,
            @Value("${iam.workflow.outbox-cleanup-batch-size:500}") int batchSize,
            @Value("${iam.workflow.outbox-cleanup-max-batches:20}") int maxBatches) {
        return new ScheduledWorkflowOutboxCleanupTask(
                mapper,
                distributedLockProvider == null ? null : distributedLockProvider.getIfAvailable(),
                workflowClock,
                java.time.Duration.ofDays(Math.max(1, retentionDays)),
                batchSize,
                maxBatches);
    }
}
