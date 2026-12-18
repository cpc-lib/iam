package cc.ivera.iam.workflow.infrastructure.config;

import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.lock.DistributedLockPort;
import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort;
import cc.ivera.iam.workflow.application.port.out.IdentityDirectoryClientPort;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.workflow.application.port.out.WorkflowActionLogRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowCallbackOutboxRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowCcRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowModelRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowRouteBindingRepository;
import cc.ivera.iam.workflow.application.service.DispatchWorkflowCallbackUseCase;
import cc.ivera.iam.workflow.application.service.HandleApprovalTaskUseCase;
import cc.ivera.iam.workflow.application.service.ManageWorkflowModelUseCase;
import cc.ivera.iam.workflow.application.service.ManageWorkflowRouteUseCase;
import cc.ivera.iam.workflow.application.service.QueryWorkflowWorkbenchUseCase;
import cc.ivera.iam.workflow.application.service.StartWorkflowInstanceUseCase;
import cc.ivera.iam.workflow.domain.service.BpmnSecurityValidator;
import cc.ivera.iam.workflow.domain.service.RouteConditionMatcher;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Clock;

/**
 * 工作流应用用例与回调补偿调度器装配。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.workflow", name = "enabled", havingValue = "true")
public class WorkflowUseCaseConfiguration {

    @Bean
    public ManageWorkflowModelUseCase manageWorkflowModelUseCase(
            WorkflowModelRepository modelRepository,
            FlowableEnginePort flowableEnginePort,
            BpmnSecurityValidator securityValidator,
            PositiveIdGenerator idGenerator,
            Clock workflowClock,
            ObjectProvider<AuditEventRecorder> auditEventRecorderProvider) {
        return new ManageWorkflowModelUseCase(
                modelRepository, flowableEnginePort, securityValidator, idGenerator, workflowClock,
                auditEventRecorderProvider.getIfAvailable());
    }

    @Bean
    public ManageWorkflowRouteUseCase manageWorkflowRouteUseCase(
            WorkflowRouteBindingRepository routeRepository,
            WorkflowModelRepository modelRepository,
            FlowableEnginePort flowableEnginePort,
            RouteConditionMatcher conditionMatcher,
            PositiveIdGenerator idGenerator,
            Clock workflowClock) {
        return new ManageWorkflowRouteUseCase(
                routeRepository, modelRepository, flowableEnginePort, conditionMatcher, idGenerator, workflowClock);
    }

    @Bean
    public DispatchWorkflowCallbackUseCase dispatchWorkflowCallbackUseCase(
            WorkflowCallbackOutboxRepository outboxRepository,
            IdentityDirectoryClientPort identityDirectoryClientPort,
            Clock workflowClock) {
        return new DispatchWorkflowCallbackUseCase(outboxRepository, identityDirectoryClientPort, workflowClock);
    }

    @Bean
    public StartWorkflowInstanceUseCase startWorkflowInstanceUseCase(
            ManageWorkflowRouteUseCase routeUseCase,
            FlowableEnginePort flowableEnginePort,
            WorkflowInstanceExtRepository instanceExtRepository,
            WorkflowActionLogRepository actionLogRepository,
            PositiveIdGenerator idGenerator,
            Clock workflowClock) {
        return new StartWorkflowInstanceUseCase(
                routeUseCase, flowableEnginePort, instanceExtRepository, actionLogRepository, idGenerator, workflowClock);
    }

    @Bean
    public HandleApprovalTaskUseCase handleApprovalTaskUseCase(
            FlowableEnginePort flowableEnginePort,
            WorkflowInstanceExtRepository instanceExtRepository,
            WorkflowActionLogRepository actionLogRepository,
            WorkflowCallbackOutboxRepository outboxRepository,
            DispatchWorkflowCallbackUseCase dispatchWorkflowCallbackUseCase,
            PositiveIdGenerator idGenerator,
            Clock workflowClock) {
        return new HandleApprovalTaskUseCase(
                flowableEnginePort, instanceExtRepository, actionLogRepository,
                outboxRepository, dispatchWorkflowCallbackUseCase, idGenerator, workflowClock);
    }

    @Bean
    public QueryWorkflowWorkbenchUseCase queryWorkflowWorkbenchUseCase(
            FlowableEnginePort flowableEnginePort,
            WorkflowInstanceExtRepository instanceExtRepository,
            WorkflowActionLogRepository actionLogRepository,
            WorkflowCcRepository ccRepository,
            Clock workflowClock) {
        return new QueryWorkflowWorkbenchUseCase(
                flowableEnginePort, instanceExtRepository, actionLogRepository, ccRepository, workflowClock);
    }

    @Bean
    public OutboxCallbackScheduler outboxCallbackScheduler(
            DispatchWorkflowCallbackUseCase dispatcher,
            ObjectProvider<DistributedLockPort> distributedLockProvider) {
        return new OutboxCallbackScheduler(
                dispatcher,
                distributedLockProvider == null ? null : distributedLockProvider.getIfAvailable());
    }

    public static final class OutboxCallbackScheduler {
        private static final String LOCK_KEY = "iam:lock:workflow:outbox-dispatch";
        private static final java.time.Duration LOCK_LEASE = java.time.Duration.ofSeconds(60);

        private final DispatchWorkflowCallbackUseCase dispatcher;
        private final DistributedLockPort distributedLock;

        public OutboxCallbackScheduler(DispatchWorkflowCallbackUseCase dispatcher) {
            this(dispatcher, null);
        }

        public OutboxCallbackScheduler(
                DispatchWorkflowCallbackUseCase dispatcher,
                DistributedLockPort distributedLock) {
            this.dispatcher = dispatcher;
            this.distributedLock = distributedLock;
        }

        @Scheduled(fixedDelayString = "${iam.workflow.outbox-dispatch-interval-ms:5000}")
        public void pollAndDispatch() {
            if (distributedLock != null) {
                distributedLock.runWithLock(LOCK_KEY, LOCK_LEASE, () -> dispatcher.dispatchPendingBatch(50));
                return;
            }
            dispatcher.dispatchPendingBatch(50);
        }
    }
}
