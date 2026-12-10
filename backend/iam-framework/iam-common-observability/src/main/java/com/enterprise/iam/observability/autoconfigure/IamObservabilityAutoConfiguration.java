package com.enterprise.iam.observability.autoconfigure;

import com.enterprise.iam.observability.metrics.IamSecurityMetrics;
import com.enterprise.iam.observability.trace.ReactiveTraceWebFilter;
import com.enterprise.iam.observability.trace.ServletTraceMdcFilter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.actuate.autoconfigure.metrics.MeterRegistryCustomizer;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;

/**
 * Spring Boot auto-configuration for IAM observability:
 * <ul>
 *     <li>Attaches consistent {@code application} and {@code env} common tags to Micrometer/Prometheus.</li>
 *     <li>Registers {@link ServletTraceMdcFilter} (Servlet services) or {@link ReactiveTraceWebFilter} (Gateway).</li>
 *     <li>Exposes {@link IamSecurityMetrics} when a {@link MeterRegistry} is present.</li>
 * </ul>
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "iam.observability", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(IamObservabilityProperties.class)
public class IamObservabilityAutoConfiguration {

    @Bean
    @ConditionalOnClass(MeterRegistryCustomizer.class)
    public MeterRegistryCustomizer<MeterRegistry> iamCommonTagsMeterRegistryCustomizer(
            Environment environment,
            IamObservabilityProperties properties) {
        String applicationName = environment.getProperty("spring.application.name", "enterprise-iam");
        String[] activeProfiles = environment.getActiveProfiles();
        String envTag = activeProfiles.length > 0 ? String.join(",", activeProfiles) : properties.getEnvironment();
        return registry -> registry.config().commonTags(
                "application", applicationName,
                "env", envTag);
    }

    @Bean
    @ConditionalOnBean(MeterRegistry.class)
    @ConditionalOnMissingBean
    IamSecurityMetrics iamSecurityMetrics(MeterRegistry meterRegistry) {
        return new IamSecurityMetrics(meterRegistry);
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    @ConditionalOnClass(name = "jakarta.servlet.Filter")
    static class ServletTraceConfiguration {

        @Bean
        @ConditionalOnMissingBean(name = "iamServletTraceMdcFilterRegistration")
        FilterRegistrationBean<ServletTraceMdcFilter> iamServletTraceMdcFilterRegistration() {
            FilterRegistrationBean<ServletTraceMdcFilter> registration =
                    new FilterRegistrationBean<>(new ServletTraceMdcFilter());
            registration.setName("iamServletTraceMdcFilter");
            registration.addUrlPatterns("/*");
            registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 5);
            return registration;
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
    @ConditionalOnClass(name = "org.springframework.web.server.WebFilter")
    static class ReactiveTraceConfiguration {

        @Bean
        @ConditionalOnMissingBean
        ReactiveTraceWebFilter iamReactiveTraceWebFilter() {
            return new ReactiveTraceWebFilter();
        }
    }
}
