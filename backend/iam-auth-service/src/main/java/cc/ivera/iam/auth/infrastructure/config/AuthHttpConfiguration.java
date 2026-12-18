package cc.ivera.iam.auth.infrastructure.config;

import cc.ivera.iam.auth.application.port.in.ChangePasswordUseCase;
import cc.ivera.iam.auth.application.port.out.AuthenticationAttemptSink;
import cc.ivera.iam.auth.application.port.out.CredentialRepository;
import cc.ivera.iam.auth.application.port.out.LoginAuditOutboxAppender;
import cc.ivera.iam.auth.application.port.out.LoginIdentityDirectory;
import cc.ivera.iam.auth.application.port.out.LoginSessionIssuer;
import cc.ivera.iam.auth.application.port.out.PasswordHasher;
import cc.ivera.iam.auth.application.port.out.PasswordVerifier;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.auth.application.port.out.SessionProjectionOutboxAppender;
import cc.ivera.iam.auth.application.port.out.SessionQueryRepository;
import cc.ivera.iam.auth.application.port.out.SessionRevoker;
import cc.ivera.iam.auth.application.port.out.TenantSecurityPolicyPort;
import cc.ivera.iam.auth.application.port.out.WebAuthnRepository;
import cc.ivera.iam.auth.application.service.AuthenticateLoginUseCase;
import cc.ivera.iam.auth.application.service.ManageTotpMfaUseCase;
import cc.ivera.iam.auth.application.service.SessionQueryUseCase;
import cc.ivera.iam.auth.application.service.WebAuthnPasskeyUseCase;
import cc.ivera.iam.auth.infrastructure.persistence.JdbcAuthenticationAttemptSink;
import cc.ivera.iam.auth.infrastructure.persistence.JdbcCredentialRepository;
import cc.ivera.iam.auth.infrastructure.persistence.JdbcLoginIdentityDirectory;
import cc.ivera.iam.auth.infrastructure.persistence.JdbcSessionQueryRepository;
import cc.ivera.iam.auth.infrastructure.persistence.JdbcSessionRevoker;
import cc.ivera.iam.auth.infrastructure.persistence.JdbcWebAuthnRepository;
import cc.ivera.iam.common.core.id.TimeOrderedPositiveIdGenerator;
import cc.ivera.iam.auth.infrastructure.persistence.TransactionalJdbcPasswordChanger;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import cc.ivera.iam.auth.infrastructure.security.Argon2idPasswordVerifier;
import cc.ivera.iam.auth.infrastructure.security.HmacSha256RefreshTokenHasher;
import cc.ivera.iam.auth.infrastructure.properties.SessionIssuanceProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.auth.http", name = "enabled", havingValue = "true")
public class AuthHttpConfiguration {

    @Bean
    public Clock authHttpClock() {
        return Clock.systemUTC();
    }

    @Bean
    public LoginIdentityDirectory loginIdentityDirectory(AuthPersistenceMapper mapper) {
        return new JdbcLoginIdentityDirectory(mapper);
    }

    @Bean
    public CredentialRepository credentialRepository(AuthPersistenceMapper mapper) {
        return new JdbcCredentialRepository(mapper);
    }

    @Bean
    public PasswordHasher passwordVerifier() {
        return new Argon2idPasswordVerifier();
    }

    @Bean
    public AuthenticationAttemptSink authenticationAttemptSink(
            AuthPersistenceMapper mapper,
            PositiveIdGenerator idGenerator,
            Clock authHttpClock) {
        return new JdbcAuthenticationAttemptSink(
                mapper,
                idGenerator,
                authHttpClock,
                5,
                Duration.ofMinutes(15),
                Duration.ofMinutes(15));
    }

    @Bean
    public AuthenticateLoginUseCase authenticateLoginUseCase(
            LoginIdentityDirectory identityDirectory,
            CredentialRepository credentialRepository,
            PasswordVerifier passwordVerifier,
            LoginSessionIssuer sessionIssuer,
            AuthenticationAttemptSink attemptSink,
            Clock authHttpClock,
            ObjectProvider<ManageTotpMfaUseCase> totpMfaUseCaseProvider,
            ObjectProvider<TenantSecurityPolicyPort> tenantSecurityPolicyPortProvider) {
        return new AuthenticateLoginUseCase(
                identityDirectory, credentialRepository, passwordVerifier, sessionIssuer,
                attemptSink, authHttpClock,
                totpMfaUseCaseProvider.getIfAvailable(),
                tenantSecurityPolicyPortProvider.getIfAvailable());
    }

    @Bean
    public SessionRevoker sessionRevoker(
            AuthPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            Clock authHttpClock,
            ObjectProvider<SessionProjectionOutboxAppender> projectionAppenderProvider,
            PositiveIdGenerator idGenerator) {
        return new JdbcSessionRevoker(
                mapper,
                transactionManager,
                authHttpClock,
                projectionAppenderProvider.getIfAvailable(),
                idGenerator);
    }

    @Bean
    public ChangePasswordUseCase changePasswordUseCase(
            AuthPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            PasswordHasher passwordHasher,
            HmacSha256RefreshTokenHasher refreshTokenHasher,
            PositiveIdGenerator idGenerator,
            SessionProjectionOutboxAppender projectionAppender,
            LoginAuditOutboxAppender auditAppender,
            Clock authHttpClock,
            SessionIssuanceProperties properties) {
        return new TransactionalJdbcPasswordChanger(
                mapper,
                transactionManager,
                passwordHasher,
                refreshTokenHasher,
                idGenerator,
                projectionAppender,
                auditAppender,
                authHttpClock,
                properties);
    }

    @Bean
    @ConditionalOnMissingBean(PositiveIdGenerator.class)
    public PositiveIdGenerator authHttpPositiveIdGenerator(
            Clock authHttpClock,
            @Value("${iam.auth.session-issuance.node-id:1}") int nodeId) {
        return new TimeOrderedPositiveIdGenerator(authHttpClock, nodeId);
    }

    @Bean
    public WebAuthnRepository webAuthnRepository(AuthPersistenceMapper mapper) {
        return new JdbcWebAuthnRepository(mapper);
    }

    @Bean
    public WebAuthnPasskeyUseCase webAuthnPasskeyUseCase(
            WebAuthnRepository webAuthnRepository,
            PositiveIdGenerator idGenerator,
            Clock authHttpClock,
            @Value("${iam.auth.webauthn.allowed-rp-ids:localhost,iam.example.com}") String allowedRpIdsCsv) {
        Set<String> allowedRpIds = Arrays.stream(allowedRpIdsCsv.split(","))
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .collect(Collectors.toUnmodifiableSet());
        return new WebAuthnPasskeyUseCase(webAuthnRepository, idGenerator, authHttpClock, allowedRpIds);
    }

    @Bean
    public SessionQueryRepository sessionQueryRepository(
            AuthPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            Clock authHttpClock,
            ObjectProvider<SessionProjectionOutboxAppender> projectionAppenderProvider,
            PositiveIdGenerator idGenerator) {
        return new JdbcSessionQueryRepository(
                mapper,
                transactionManager,
                authHttpClock,
                projectionAppenderProvider.getIfAvailable(),
                idGenerator);
    }

    @Bean
    public SessionQueryUseCase sessionQueryUseCase(SessionQueryRepository sessionQueryRepository) {
        return new SessionQueryUseCase(sessionQueryRepository);
    }
}
