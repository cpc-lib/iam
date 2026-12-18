package cc.ivera.iam.auth.infrastructure.config;

import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.auth.application.port.out.ServiceApiKeyRepository;
import cc.ivera.iam.auth.application.port.out.UserTotpRepository;
import cc.ivera.iam.auth.application.service.ManageServiceApiKeyUseCase;
import cc.ivera.iam.auth.application.service.ManageTotpMfaUseCase;
import cc.ivera.iam.auth.domain.service.TotpSecretCipher;
import cc.ivera.iam.auth.infrastructure.persistence.JdbcServiceApiKeyRepository;
import cc.ivera.iam.auth.infrastructure.persistence.JdbcUserTotpRepository;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.MfaAndApiKeyMapper;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.common.security.access.AccessTokenSigner;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * DEF-169 Phase 1: TOTP MFA & Service Account API Key wiring in {@code iam-auth-service}.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.auth.http", name = "enabled", havingValue = "true")
public class MfaAndApiKeyConfiguration {

    @Bean
    public UserTotpRepository userTotpRepository(MfaAndApiKeyMapper mapper) {
        return new JdbcUserTotpRepository(mapper);
    }

    @Bean
    public ServiceApiKeyRepository serviceApiKeyRepository(MfaAndApiKeyMapper mapper) {
        return new JdbcServiceApiKeyRepository(mapper);
    }

    @Bean
    public ManageTotpMfaUseCase manageTotpMfaUseCase(
            UserTotpRepository userTotpRepository,
            @Qualifier("authHttpPositiveIdGenerator") PositiveIdGenerator idGenerator,
            @Qualifier("authHttpClock") Clock clock,
            @Value("${iam.auth.totp.issuer:IAM-Platform}") String issuer,
            @Value("${iam.auth.totp.encryption-key:dev-only-totp-aes256-key-change-in-prod}") String encryptionKey,
            ObjectProvider<AuditEventRecorder> auditEventRecorderProvider) {
        return new ManageTotpMfaUseCase(
                userTotpRepository, idGenerator, clock, issuer,
                new TotpSecretCipher(encryptionKey), auditEventRecorderProvider.getIfAvailable());
    }

    @Bean
    public ManageServiceApiKeyUseCase manageServiceApiKeyUseCase(
            ServiceApiKeyRepository serviceApiKeyRepository,
            @Qualifier("authHttpPositiveIdGenerator") PositiveIdGenerator idGenerator,
            @Qualifier("authHttpClock") Clock clock,
            ObjectProvider<AuditEventRecorder> auditEventRecorderProvider,
            ObjectProvider<AccessTokenSigner> accessTokenSignerProvider) {
        return new ManageServiceApiKeyUseCase(
                serviceApiKeyRepository, idGenerator, clock,
                auditEventRecorderProvider.getIfAvailable(),
                accessTokenSignerProvider.getIfAvailable());
    }
}
