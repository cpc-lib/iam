package cc.ivera.iam.workflow.infrastructure.config;

import cc.ivera.iam.workflow.application.port.out.IdentityDirectoryClientPort;
import cc.ivera.iam.workflow.application.port.out.OrganizationLeaderClientPort;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.workflow.application.port.out.WorkflowActionLogRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowCallbackOutboxRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowCcRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import cc.ivera.iam.workflow.domain.service.CountersignDecisionEvaluator;
import cc.ivera.iam.workflow.infrastructure.client.HttpIdentityDirectoryAdapter;
import cc.ivera.iam.workflow.infrastructure.client.HttpOrganizationLeaderAdapter;
import cc.ivera.iam.workflow.infrastructure.flowable.FlowableAssigneeResolverBean;
import cc.ivera.iam.workflow.infrastructure.flowable.FlowableCcDelegate;
import cc.ivera.iam.workflow.infrastructure.flowable.FlowableCountersignBean;
import cc.ivera.iam.workflow.infrastructure.flowable.FlowableTimeoutDelegate;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flowable.engine.RepositoryService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * 工作流出站 HTTP 客户端与 Flowable 委托 Bean 装配。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.workflow", name = "enabled", havingValue = "true")
public class WorkflowClientConfiguration {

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
            Clock workflowClock,
            WorkflowInstanceExtRepository instanceExtRepository,
            WorkflowCallbackOutboxRepository outboxRepository) {
        return new FlowableTimeoutDelegate(
                actionLogRepository, idGenerator, workflowClock, instanceExtRepository, outboxRepository);
    }
}
