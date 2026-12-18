package cc.ivera.iam.security.autoconfigure;

import cc.ivera.iam.security.permission.HttpPermissionDecisionClient;
import cc.ivera.iam.security.permission.PermissionDecisionClient;
import cc.ivera.iam.security.permission.PermissionEnforcementInterceptor;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Registers the business PEP interceptor when
 * {@code iam.security.authorization.enabled=true} (SPEC 1.5 / DEF-032).
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(
        prefix = "iam.security.authorization",
        name = "enabled",
        havingValue = "true")
@EnableConfigurationProperties(IamAuthorizationEnforcementProperties.class)
public class IamAuthorizationEnforcementAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    PermissionDecisionClient permissionDecisionClient(
            IamAuthorizationEnforcementProperties properties,
            @Value("${spring.application.name}") String serviceName) {
        properties.validateEnabledConfiguration();
        return new HttpPermissionDecisionClient(
                properties.getDecisionUrl(),
                properties.getInternalTokenHeader(),
                properties.getInternalToken(),
                serviceName,
                properties.getTimeout());
    }

    @Bean
    PermissionEnforcementInterceptor permissionEnforcementInterceptor(
            PermissionDecisionClient permissionDecisionClient,
            ObjectProvider<PermissionEnforcementInterceptor.DecisionMetricsRecorder> metricsRecorderProvider) {
        return new PermissionEnforcementInterceptor(
                permissionDecisionClient,
                metricsRecorderProvider.getIfAvailable(() -> PermissionEnforcementInterceptor.DecisionMetricsRecorder.NOOP));
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(MeterRegistry.class)
    static class MicrometerPepMetricsConfiguration {

        @Bean
        @ConditionalOnMissingBean
        PermissionEnforcementInterceptor.DecisionMetricsRecorder micrometerDecisionMetricsRecorder(
                ObjectProvider<MeterRegistry> meterRegistryProvider) {
            MeterRegistry registry = meterRegistryProvider.getIfAvailable();
            if (registry == null) {
                return PermissionEnforcementInterceptor.DecisionMetricsRecorder.NOOP;
            }
            return (resource, operation, outcome, duration) -> {
                String res = resource == null || resource.isBlank() ? "unknown" : resource;
                String op = operation == null || operation.isBlank() ? "unknown" : operation;
                String out = outcome == null || outcome.isBlank() ? "UNKNOWN" : outcome;
                Counter.builder("iam.pep.decisions")
                        .description("Server-side PEP authorization enforcement outcomes")
                        .tag("resource", res)
                        .tag("operation", op)
                        .tag("outcome", out)
                        .register(registry)
                        .increment();
                if (duration != null && !duration.isNegative()) {
                    Timer.builder("iam.pep.decision.duration")
                            .description("Server-side PEP authorization enforcement latency")
                            .tag("resource", res)
                            .tag("operation", op)
                            .tag("outcome", out)
                            .register(registry)
                            .record(duration);
                }
            };
        }
    }

    @Bean
    WebMvcConfigurer iamPermissionEnforcementWebMvcConfigurer(
            PermissionEnforcementInterceptor permissionEnforcementInterceptor) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(permissionEnforcementInterceptor)
                        .addPathPatterns("/**");
            }
        };
    }
}
