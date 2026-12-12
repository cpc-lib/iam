package cc.ivera.iam.workflow.infrastructure.config;

import cc.ivera.iam.workflow.application.port.out.WorkflowActionLogRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowCallbackOutboxRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowCcRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowInstanceExtRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowModelRepository;
import cc.ivera.iam.workflow.application.port.out.WorkflowRouteBindingRepository;
import cc.ivera.iam.workflow.infrastructure.persistence.JdbcWorkflowActionLogRepository;
import cc.ivera.iam.workflow.infrastructure.persistence.JdbcWorkflowCallbackOutboxRepository;
import cc.ivera.iam.workflow.infrastructure.persistence.JdbcWorkflowCcRepository;
import cc.ivera.iam.workflow.infrastructure.persistence.JdbcWorkflowInstanceExtRepository;
import cc.ivera.iam.workflow.infrastructure.persistence.JdbcWorkflowModelRepository;
import cc.ivera.iam.workflow.infrastructure.persistence.JdbcWorkflowRouteBindingRepository;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.WorkflowPersistenceMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 工作流出站仓储适配器装配。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.workflow", name = "enabled", havingValue = "true")
public class WorkflowRepositoryConfiguration {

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
}
