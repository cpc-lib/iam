package cc.ivera.iam.gateway.config;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration(proxyBeanMethods = false)
@Profile("prod")
public class GatewayProductionSecurityConfiguration {

    @Bean
    InitializingBean gatewayProductionSecurityGuard(
            @Value("${iam.gateway.access-authentication.enabled:false}") boolean accessAuthenticationEnabled,
            @Value("${iam.gateway.delegation.enabled:false}") boolean delegationEnabled) {
        return () -> {
            if (!accessAuthenticationEnabled) {
                throw new IllegalStateException(
                        "iam.gateway.access-authentication.enabled must be true when the prod profile is active");
            }
            if (!delegationEnabled) {
                throw new IllegalStateException(
                        "iam.gateway.delegation.enabled must be true when the prod profile is active");
            }
        };
    }
}
