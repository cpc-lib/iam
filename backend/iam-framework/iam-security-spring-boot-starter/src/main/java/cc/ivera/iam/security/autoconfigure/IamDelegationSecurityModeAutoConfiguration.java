package cc.ivera.iam.security.autoconfigure;

import cc.ivera.iam.security.delegation.PathPatternDelegationRequestMatcher;
import cc.ivera.iam.security.delegation.RequestTraceIdResolver;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.security.web.util.matcher.RequestMatcher;

import java.util.Arrays;

/** Fail-closed request handling and production guards for disabled delegation authentication. */
@AutoConfiguration(after = IamDelegationSecurityAutoConfiguration.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(IamDelegationSecurityProperties.class)
public class IamDelegationSecurityModeAutoConfiguration {

    @Bean
    InitializingBean iamDelegationSecurityModeGuard(
            IamDelegationSecurityProperties properties,
            Environment environment) {
        return () -> {
            boolean production = Arrays.asList(environment.getActiveProfiles()).contains("prod");
            if (production && !properties.isEnabled()) {
                throw new IllegalStateException(
                        "iam.security.delegation.enabled must be true when the prod profile is active");
            }
            if (production && properties.isAllowUntrustedTenantHeader()) {
                throw new IllegalStateException(
                        "iam.security.delegation.allow-untrusted-tenant-header must be false when the prod profile is active");
            }
        };
    }

    @Bean("iamDelegationProtectedRequestMatcher")
    @ConditionalOnMissingBean(name = "iamDelegationProtectedRequestMatcher")
    @ConditionalOnProperty(
            prefix = "iam.security.delegation",
            name = "enabled",
            havingValue = "false",
            matchIfMissing = true)
    RequestMatcher iamDelegationProtectedRequestMatcher(IamDelegationSecurityProperties properties) {
        return new PathPatternDelegationRequestMatcher(
                properties.getProtectedPaths(),
                properties.getExcludedPaths());
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(
            prefix = "iam.security.delegation",
            name = "enabled",
            havingValue = "false",
            matchIfMissing = true)
    RequestTraceIdResolver iamRequestTraceIdResolver() {
        return request -> request.getHeader("X-Request-Id");
    }

    @Bean("iamTrustedDelegationFilterRegistration")
    @ConditionalOnMissingBean(name = "iamTrustedDelegationFilterRegistration")
    @ConditionalOnProperty(
            prefix = "iam.security.delegation",
            name = "enabled",
            havingValue = "false",
            matchIfMissing = true)
    FilterRegistrationBean<TrustedDelegationFilter> iamTrustedDelegationFilterRegistration(
            RequestMatcher iamDelegationProtectedRequestMatcher,
            RequestTraceIdResolver traceIdResolver,
            IamDelegationSecurityProperties properties) {
        TrustedDelegationFilter filter = new TrustedDelegationFilter(
                iamDelegationProtectedRequestMatcher,
                traceIdResolver,
                properties.isAllowUntrustedTenantHeader());
        FilterRegistrationBean<TrustedDelegationFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setName("iamTrustedDelegationFilter");
        registration.setOrder(properties.getFilterOrder());
        registration.addUrlPatterns("/*");
        return registration;
    }
}
