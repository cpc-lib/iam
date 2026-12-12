package cc.ivera.iam.workflow.infrastructure.config;

import cc.ivera.iam.workflow.application.port.out.FlowableEnginePort;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.workflow.application.port.out.WorkflowActionLogRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowCcRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import cc.ivera.iam.workflow.domain.service.CountersignDecisionEvaluator;
import cc.ivera.iam.workflow.domain.service.NativeBpmnGraphParser;
import cc.ivera.iam.workflow.domain.service.NativeConditionEvaluator;
import cc.ivera.iam.workflow.infrastructure.flowable.FlowableCcDelegate;
import cc.ivera.iam.workflow.infrastructure.flowable.FlowableEngineAdapter;
import cc.ivera.iam.workflow.infrastructure.nativeengine.NativeApprovalEngineAdapter;
import cc.ivera.iam.workflow.infrastructure.nativeengine.NativeAssigneeResolver;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.NativeEnginePersistenceMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flowable.engine.HistoryService;
import org.flowable.engine.ManagementService;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * 工作流引擎适配器装配：Flowable 引擎与原生引擎二选一。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.workflow", name = "enabled", havingValue = "true")
public class WorkflowEngineConfiguration {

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
}
