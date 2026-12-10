package com.enterprise.iam.workflow.infrastructure.config;

import com.enterprise.iam.lock.DistributedLockPort;
import com.enterprise.iam.workflow.application.port.out.FlowableEnginePort;
import com.enterprise.iam.workflow.application.port.out.IdentityDirectoryClientPort;
import com.enterprise.iam.workflow.application.port.out.OrganizationLeaderClientPort;
import com.enterprise.iam.workflow.application.port.out.PositiveIdGenerator;
import com.enterprise.iam.workflow.application.port.out.WorkflowActionLogRepository;
import com.enterprise.iam.workflow.application.port.out.WorkflowCallbackOutboxRepository;
import com.enterprise.iam.workflow.application.port.out.WorkflowCcRepository;
import com.enterprise.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import com.enterprise.iam.workflow.application.port.out.WorkflowModelRepository;
import com.enterprise.iam.workflow.application.port.out.WorkflowRouteBindingRepository;
import com.enterprise.iam.workflow.application.service.DispatchWorkflowCallbackUseCase;
import com.enterprise.iam.workflow.application.service.HandleApprovalTaskUseCase;
import com.enterprise.iam.workflow.application.service.ManageWorkflowModelUseCase;
import com.enterprise.iam.workflow.application.service.ManageWorkflowRouteUseCase;
import com.enterprise.iam.workflow.application.service.QueryWorkflowWorkbenchUseCase;
import com.enterprise.iam.workflow.application.service.StartWorkflowInstanceUseCase;
import com.enterprise.iam.workflow.domain.service.BpmnSecurityValidator;
import com.enterprise.iam.workflow.domain.service.CountersignDecisionEvaluator;
import com.enterprise.iam.workflow.domain.service.NativeBpmnGraphParser;
import com.enterprise.iam.workflow.domain.service.NativeConditionEvaluator;
import com.enterprise.iam.workflow.domain.service.RouteConditionMatcher;
import com.enterprise.iam.workflow.infrastructure.client.HttpIdentityDirectoryAdapter;
import com.enterprise.iam.workflow.infrastructure.client.HttpOrganizationLeaderAdapter;
import com.enterprise.iam.workflow.infrastructure.flowable.FlowableAssigneeResolverBean;
import com.enterprise.iam.workflow.infrastructure.flowable.FlowableCcDelegate;
import com.enterprise.iam.workflow.infrastructure.flowable.FlowableCountersignBean;
import com.enterprise.iam.workflow.infrastructure.flowable.FlowableEngineAdapter;
import com.enterprise.iam.workflow.infrastructure.flowable.FlowableTimeoutDelegate;
import com.enterprise.iam.workflow.infrastructure.nativeengine.NativeApprovalEngineAdapter;
import com.enterprise.iam.workflow.infrastructure.nativeengine.NativeAssigneeResolver;
import com.enterprise.iam.workflow.infrastructure.nativeengine.NativeTaskTimeoutScanner;
import com.enterprise.iam.workflow.infrastructure.persistence.JdbcWorkflowActionLogRepository;
import com.enterprise.iam.workflow.infrastructure.persistence.JdbcWorkflowCallbackOutboxRepository;
import com.enterprise.iam.workflow.infrastructure.persistence.JdbcWorkflowCcRepository;
import com.enterprise.iam.workflow.infrastructure.persistence.JdbcWorkflowInstanceExtRepository;
import com.enterprise.iam.workflow.infrastructure.persistence.JdbcWorkflowModelRepository;
import com.enterprise.iam.workflow.infrastructure.persistence.JdbcWorkflowRouteBindingRepository;
import com.enterprise.iam.workflow.infrastructure.persistence.TimeOrderedPositiveIdGenerator;
import com.enterprise.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper;
import com.enterprise.iam.workflow.infrastructure.persistence.mapper.WorkflowPersistenceMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flowable.engine.HistoryService;
import org.flowable.engine.ManagementService;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.workflow", name = "enabled", havingValue = "true")
public class WorkflowConfiguration {

    @Bean
    public Clock workflowClock() {
        return Clock.systemUTC();
    }

    @Bean
    public PositiveIdGenerator workflowIdGenerator(
            Clock workflowClock,
            @Value("${iam.workflow.node-id:1}") int nodeId) {
        return new TimeOrderedPositiveIdGenerator(workflowClock, nodeId);
    }

    @Bean
    public BpmnSecurityValidator bpmnSecurityValidator() {
        return new BpmnSecurityValidator();
    }

    @Bean
    public RouteConditionMatcher routeConditionMatcher() {
        return new RouteConditionMatcher();
    }

    @Bean
    public CountersignDecisionEvaluator countersignDecisionEvaluator() {
        return new CountersignDecisionEvaluator();
    }

    @Bean
    public NativeBpmnGraphParser nativeBpmnGraphParser() {
        return new NativeBpmnGraphParser();
    }

    @Bean
    public NativeConditionEvaluator nativeConditionEvaluator() {
        return new NativeConditionEvaluator();
    }

    @Bean
    public NativeAssigneeResolver nativeAssigneeResolver(
            IdentityDirectoryClientPort identityDirectoryClientPort,
            OrganizationLeaderClientPort organizationLeaderClientPort,
            ObjectMapper objectMapper,
            @Value("${iam.workflow.strict-directory-validation:true}") boolean strictDirectoryValidation) {
        return new NativeAssigneeResolver(
                identityDirectoryClientPort, organizationLeaderClientPort, objectMapper, strictDirectoryValidation);
    }

    @Bean
    public WorkflowModelRepository workflowModelRepository(WorkflowPersistenceMapper mapper) {
        return new JdbcWorkflowModelRepository(mapper);
    }

    @Bean
    public WorkflowRouteBindingRepository workflowRouteBindingRepository(WorkflowPersistenceMapper mapper) {
        return new JdbcWorkflowRouteBindingRepository(mapper);
    }

    @Bean
    public WorkflowInstanceExtRepository workflowInstanceExtRepository(WorkflowPersistenceMapper mapper) {
        return new JdbcWorkflowInstanceExtRepository(mapper);
    }

    @Bean
    public WorkflowCcRepository workflowCcRepository(WorkflowPersistenceMapper mapper) {
        return new JdbcWorkflowCcRepository(mapper);
    }

    @Bean
    public WorkflowActionLogRepository workflowActionLogRepository(WorkflowPersistenceMapper mapper) {
        return new JdbcWorkflowActionLogRepository(mapper);
    }

    @Bean
    public WorkflowCallbackOutboxRepository workflowCallbackOutboxRepository(WorkflowPersistenceMapper mapper) {
        return new JdbcWorkflowCallbackOutboxRepository(mapper);
    }

    @Bean
    public IdentityDirectoryClientPort identityDirectoryClientPort(
            @Value("${iam.workflow.identity-base-url:http://localhost:8082}") String identityBaseUrl,
            ObjectMapper objectMapper) {
        return new HttpIdentityDirectoryAdapter(identityBaseUrl, objectMapper);
    }

    @Bean
    public OrganizationLeaderClientPort organizationLeaderClientPort(
            @Value("${iam.workflow.organization-base-url:http://localhost:8083}") String organizationBaseUrl,
            ObjectMapper objectMapper) {
        return new HttpOrganizationLeaderAdapter(organizationBaseUrl, objectMapper);
    }

    @Bean(name = "iamAssigneeResolver")
    @ConditionalOnProperty(prefix = "iam.workflow", name = "engine", havingValue = "flowable", matchIfMissing = true)
    public FlowableAssigneeResolverBean iamAssigneeResolver(
            RepositoryService repositoryService,
            IdentityDirectoryClientPort identityDirectoryClientPort,
            OrganizationLeaderClientPort organizationLeaderClientPort,
            ObjectMapper objectMapper,
            @Value("${iam.workflow.strict-directory-validation:true}") boolean strictDirectoryValidation) {
        return new FlowableAssigneeResolverBean(
                repositoryService, identityDirectoryClientPort, organizationLeaderClientPort,
                objectMapper, strictDirectoryValidation);
    }

    @Bean(name = "iamCountersign")
    @ConditionalOnProperty(prefix = "iam.workflow", name = "engine", havingValue = "flowable", matchIfMissing = true)
    public FlowableCountersignBean iamCountersign(
            RepositoryService repositoryService,
            CountersignDecisionEvaluator countersignDecisionEvaluator) {
        return new FlowableCountersignBean(repositoryService, countersignDecisionEvaluator);
    }

    @Bean(name = "iamCcDelegate")
    @ConditionalOnProperty(prefix = "iam.workflow", name = "engine", havingValue = "flowable", matchIfMissing = true)
    public FlowableCcDelegate iamCcDelegate(
            RepositoryService repositoryService,
            FlowableAssigneeResolverBean iamAssigneeResolver,
            WorkflowCcRepository ccRepository,
            WorkflowActionLogRepository actionLogRepository,
            PositiveIdGenerator idGenerator,
            Clock workflowClock) {
        return new FlowableCcDelegate(
                repositoryService, iamAssigneeResolver, ccRepository, actionLogRepository, idGenerator, workflowClock);
    }

    @Bean(name = "iamTimeoutDelegate")
    @ConditionalOnProperty(prefix = "iam.workflow", name = "engine", havingValue = "flowable", matchIfMissing = true)
    public FlowableTimeoutDelegate iamTimeoutDelegate(
            WorkflowActionLogRepository actionLogRepository,
            PositiveIdGenerator idGenerator,
            Clock workflowClock) {
        return new FlowableTimeoutDelegate(actionLogRepository, idGenerator, workflowClock);
    }

    @Bean
    @ConditionalOnProperty(prefix = "iam.workflow", name = "engine", havingValue = "flowable", matchIfMissing = true)
    public FlowableEnginePort flowableEnginePort(
            RepositoryService repositoryService,
            RuntimeService runtimeService,
            TaskService taskService,
            HistoryService historyService,
            ManagementService managementService,
            WorkflowInstanceExtRepository instanceExtRepository,
            FlowableCcDelegate iamCcDelegate) {
        return new FlowableEngineAdapter(
                repositoryService, runtimeService, taskService, historyService, managementService,
                instanceExtRepository, iamCcDelegate);
    }

    @Bean
    @ConditionalOnProperty(prefix = "iam.workflow", name = "engine", havingValue = "native")
    public FlowableEnginePort nativeApprovalEnginePort(
            NativeEnginePersistenceMapper nativeMapper,
            NativeBpmnGraphParser graphParser,
            NativeConditionEvaluator conditionEvaluator,
            CountersignDecisionEvaluator countersignEvaluator,
            NativeAssigneeResolver assigneeResolver,
            WorkflowInstanceExtRepository instanceExtRepository,
            WorkflowCcRepository ccRepository,
            WorkflowActionLogRepository actionLogRepository,
            PositiveIdGenerator idGenerator,
            ObjectMapper objectMapper,
            Clock workflowClock) {
        return new NativeApprovalEngineAdapter(
                nativeMapper, graphParser, conditionEvaluator, countersignEvaluator, assigneeResolver,
                instanceExtRepository, ccRepository, actionLogRepository, idGenerator, objectMapper, workflowClock);
    }

    @Bean
    public ManageWorkflowModelUseCase manageWorkflowModelUseCase(
            WorkflowModelRepository modelRepository,
            FlowableEnginePort flowableEnginePort,
            BpmnSecurityValidator securityValidator,
            PositiveIdGenerator idGenerator,
            Clock workflowClock) {
        return new ManageWorkflowModelUseCase(
                modelRepository, flowableEnginePort, securityValidator, idGenerator, workflowClock);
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

    public static final class OutboxCallbackScheduler {
        private static final String LOCK_KEY = "iam:lock:workflow:outbox-dispatch";
        private static final java.time.Duration LOCK_LEASE = java.time.Duration.ofSeconds(4);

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
