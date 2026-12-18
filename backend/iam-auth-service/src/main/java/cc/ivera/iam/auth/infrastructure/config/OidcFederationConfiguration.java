package cc.ivera.iam.auth.infrastructure.config;

import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.auth.application.port.out.OidcFederationRepository;
import cc.ivera.iam.auth.application.service.ManageOidcAndFederationUseCase;
import cc.ivera.iam.auth.infrastructure.persistence.JdbcOidcFederationRepository;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.OidcFederationMapper;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.common.security.access.AccessTokenSigner;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.auth.http", name = "enabled", havingValue = "true")
public class OidcFederationConfiguration {

    @Bean
    public OidcFederationRepository oidcFederationRepository(
            OidcFederationMapper mapper,
            ObjectMapper objectMapper) {
        return new JdbcOidcFederationRepository(mapper, objectMapper);
    }

    @Bean
    public ManageOidcAndFederationUseCase manageOidcAndFederationUseCase(
            OidcFederationRepository repository,
            @Qualifier("authHttpPositiveIdGenerator") PositiveIdGenerator idGenerator,
            @Qualifier("authHttpClock") Clock clock,
            ObjectProvider<AccessTokenSigner> accessTokenSignerProvider,
            ObjectProvider<AuditEventRecorder> auditEventRecorderProvider) {
        return new ManageOidcAndFederationUseCase(
                repository, idGenerator, clock,
                accessTokenSignerProvider.getIfAvailable(),
                auditEventRecorderProvider.getIfAvailable());
    }
}
