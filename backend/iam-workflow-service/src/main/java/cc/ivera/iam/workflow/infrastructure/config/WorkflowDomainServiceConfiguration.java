package cc.ivera.iam.workflow.infrastructure.config;

import cc.ivera.iam.workflow.application.port.out.IdentityDirectoryClientPort;
import cc.ivera.iam.workflow.application.port.out.OrganizationLeaderClientPort;
import cc.ivera.iam.workflow.domain.service.BpmnSecurityValidator;
import cc.ivera.iam.workflow.domain.service.CountersignDecisionEvaluator;
import cc.ivera.iam.workflow.domain.service.NativeBpmnGraphParser;
import cc.ivera.iam.workflow.domain.service.NativeConditionEvaluator;
import cc.ivera.iam.workflow.domain.service.RouteConditionMatcher;
import cc.ivera.iam.workflow.infrastructure.nativeengine.NativeAssigneeResolver;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 工作流纯领域服务与原生引擎解析器装配。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.workflow", name = "enabled", havingValue = "true")
public class WorkflowDomainServiceConfiguration {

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
}
