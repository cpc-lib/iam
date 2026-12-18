package cc.ivera.iam.security.autoconfigure;

import cc.ivera.iam.security.delegation.InternalServiceTokenFilter;
import cc.ivera.iam.security.delegation.PathPatternDelegationRequestMatcher;
import cc.ivera.iam.security.delegation.RequestTraceIdResolver;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;

/**
 * Auto-configuration registering {@link InternalServiceTokenFilter} when
 * {@code iam.security.internal-token.enabled=true} (DEF-019).
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(
        prefix = "iam.security.internal-token",
        name = "enabled",
        havingValue = "true")
@EnableConfigurationProperties(IamInternalTokenSecurityProperties.class)
public class IamInternalTokenSecurityAutoConfiguration {

    @Bean("iamInternalServiceTokenFilterRegistration")
    @ConditionalOnMissingBean(name = "iamInternalServiceTokenFilterRegistration")
    FilterRegistrationBean<InternalServiceTokenFilter> iamInternalServiceTokenFilterRegistration(
            IamInternalTokenSecurityProperties properties,
            ObjectProvider<RequestTraceIdResolver> traceIdResolverProvider) {
        properties.validateEnabledConfiguration();
        RequestTraceIdResolver traceIdResolver = traceIdResolverProvider.getIfAvailable(
                () -> request -> request.getHeader("X-Trace-Id"));
        InternalServiceTokenFilter filter = new InternalServiceTokenFilter(
                properties.getSecret(),
                properties.getHeaderName(),
                new PathPatternDelegationRequestMatcher(properties.getProtectedPaths()),
                properties.getAllowedCallers(),
                traceIdResolver);
        FilterRegistrationBean<InternalServiceTokenFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setName("iamInternalServiceTokenFilter");
        registration.setOrder(properties.getFilterOrder());
        registration.addUrlPatterns("/*");
        return registration;
    }
}
