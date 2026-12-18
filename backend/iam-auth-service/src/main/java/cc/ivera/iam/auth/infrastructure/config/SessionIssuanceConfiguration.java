package cc.ivera.iam.auth.infrastructure.config;

import cc.ivera.iam.auth.application.port.out.LoginSessionIssuer;
import cc.ivera.iam.auth.application.port.out.LoginAuditOutboxAppender;
import cc.ivera.iam.auth.application.port.out.LoginDeliveryConfirmer;
import cc.ivera.iam.auth.application.port.out.OrphanLoginSessionReconciler;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.auth.application.port.out.RefreshTokenRotator;
import cc.ivera.iam.auth.application.port.out.SessionProjectionOutboxAppender;
import cc.ivera.iam.common.core.id.TimeOrderedPositiveIdGenerator;
import cc.ivera.iam.auth.infrastructure.persistence.ScheduledOrphanLoginSessionReconciler;
import cc.ivera.iam.auth.infrastructure.persistence.ScheduledAuthHistoryCleanupTask;
import cc.ivera.iam.auth.infrastructure.persistence.ScheduledWebAuthnChallengeCleanupTask;
import cc.ivera.iam.lock.DistributedLockPort;
import cc.ivera.iam.auth.infrastructure.properties.SessionIssuanceProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import cc.ivera.iam.auth.infrastructure.persistence.TransactionalJdbcLoginDeliveryConfirmer;
import cc.ivera.iam.auth.infrastructure.persistence.TransactionalJdbcLoginSessionIssuer;
import cc.ivera.iam.auth.infrastructure.persistence.TransactionalJdbcOrphanLoginSessionReconciler;
import cc.ivera.iam.auth.infrastructure.persistence.TransactionalJdbcRefreshTokenRotator;
import cc.ivera.iam.auth.infrastructure.persistence.mapper.AuthPersistenceMapper;
import cc.ivera.iam.auth.infrastructure.security.HmacSha256RefreshTokenHasher;
import cc.ivera.iam.auth.infrastructure.security.RefreshTokenHashKey;
import cc.ivera.iam.auth.infrastructure.security.SecureOpaqueRefreshTokenGenerator;
import cc.ivera.iam.common.security.access.AccessTokenSigner;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.PlatformTransactionManager;

import java.security.SecureRandom;
import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@EnableConfigurationProperties(SessionIssuanceProperties.class)
@ConditionalOnProperty(
        prefix = "iam.auth.session-issuance",
        name = "enabled",
        havingValue = "true")
public class SessionIssuanceConfiguration {

    @Bean("iamSessionIssuanceClock")
    @ConditionalOnMissingBean(name = "iamSessionIssuanceClock")
    Clock iamSessionIssuanceClock() {
        return Clock.systemUTC();
    }

    @Bean("iamSessionSecureRandom")
    @ConditionalOnMissingBean(name = "iamSessionSecureRandom")
    SecureRandom iamSessionSecureRandom() {
        return new SecureRandom();
    }

    @Bean
    @ConditionalOnMissingBean(PositiveIdGenerator.class)
    PositiveIdGenerator positiveIdGenerator(
            @Qualifier("iamSessionIssuanceClock") Clock clock,
            SessionIssuanceProperties properties) {
        properties.validateEnabled();
        return new TimeOrderedPositiveIdGenerator(clock, properties.getNodeId());
    }

    @Bean
    @ConditionalOnMissingBean
    SecureOpaqueRefreshTokenGenerator secureOpaqueRefreshTokenGenerator(
            @Qualifier("iamSessionSecureRandom") SecureRandom secureRandom,
            RefreshTokenHashKey hashKey) {
        return new SecureOpaqueRefreshTokenGenerator(secureRandom, hashKey);
    }

    @Bean
    @ConditionalOnMissingBean
    HmacSha256RefreshTokenHasher hmacSha256RefreshTokenHasher(
            RefreshTokenHashKey hashKey) {
        return new HmacSha256RefreshTokenHasher(hashKey);
    }

    @Bean
    @ConditionalOnMissingBean(LoginSessionIssuer.class)
    LoginSessionIssuer loginSessionIssuer(
            AuthPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            AccessTokenSigner accessTokenSigner,
            PositiveIdGenerator idGenerator,
            SecureOpaqueRefreshTokenGenerator refreshTokenGenerator,
            HmacSha256RefreshTokenHasher refreshTokenHasher,
            SessionProjectionOutboxAppender projectionAppender,
            LoginAuditOutboxAppender auditAppender,
            @Qualifier("iamSessionIssuanceClock") Clock clock,
            SessionIssuanceProperties properties) {
        properties.validateEnabled();
        return new TransactionalJdbcLoginSessionIssuer(
                mapper,
                transactionManager,
                accessTokenSigner,
                idGenerator,
                refreshTokenGenerator,
                refreshTokenHasher,
                projectionAppender,
                auditAppender,
                clock,
                properties);
    }

    @Bean
    @ConditionalOnMissingBean(LoginDeliveryConfirmer.class)
    LoginDeliveryConfirmer loginDeliveryConfirmer(
            AuthPersistenceMapper mapper,
            HmacSha256RefreshTokenHasher refreshTokenHasher,
            PlatformTransactionManager transactionManager,
            @Qualifier("iamSessionIssuanceClock") Clock clock,
            SessionIssuanceProperties properties) {
        return new TransactionalJdbcLoginDeliveryConfirmer(
                mapper, refreshTokenHasher, transactionManager, clock, properties);
    }

    @Bean
    @ConditionalOnMissingBean(OrphanLoginSessionReconciler.class)
    OrphanLoginSessionReconciler orphanLoginSessionReconciler(
            AuthPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            PositiveIdGenerator idGenerator,
            SessionProjectionOutboxAppender projectionAppender,
            LoginAuditOutboxAppender auditAppender,
            @Qualifier("iamSessionIssuanceClock") Clock clock,
            SessionIssuanceProperties properties) {
        return new TransactionalJdbcOrphanLoginSessionReconciler(
                mapper,
                transactionManager,
                idGenerator,
                projectionAppender,
                auditAppender,
                clock,
                properties);
    }

    @Bean
    @ConditionalOnMissingBean
    ScheduledOrphanLoginSessionReconciler scheduledOrphanLoginSessionReconciler(
            OrphanLoginSessionReconciler reconciler) {
        return new ScheduledOrphanLoginSessionReconciler(reconciler);
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "iam.auth.webauthn.challenge-cleanup", name = "enabled", havingValue = "true")
    ScheduledWebAuthnChallengeCleanupTask scheduledWebAuthnChallengeCleanupTask(
            AuthPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            @Qualifier("iamSessionIssuanceClock") Clock clock,
            ObjectProvider<DistributedLockPort> distributedLockProvider,
            @Value("${iam.auth.webauthn.challenge-cleanup.batch-size:1000}") int batchSize,
            @Value("${iam.auth.webauthn.challenge-cleanup.max-batches-per-tick:10}") int maxBatchesPerTick) {
        return new ScheduledWebAuthnChallengeCleanupTask(
                mapper,
                transactionManager,
                clock,
                batchSize,
                maxBatchesPerTick,
                distributedLockProvider == null ? null : distributedLockProvider.getIfAvailable());
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "iam.auth.history-cleanup", name = "enabled", havingValue = "true")
    ScheduledAuthHistoryCleanupTask scheduledAuthHistoryCleanupTask(
            AuthPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            @Qualifier("iamSessionIssuanceClock") Clock clock,
            ObjectProvider<DistributedLockPort> distributedLockProvider,
            @Value("${iam.auth.history-cleanup.retention-days:30}") long retentionDays,
            @Value("${iam.auth.history-cleanup.batch-size:500}") int batchSize,
            @Value("${iam.auth.history-cleanup.max-batches-per-tick:10}") int maxBatchesPerTick) {
        return new ScheduledAuthHistoryCleanupTask(
                mapper,
                transactionManager,
                clock,
                java.time.Duration.ofDays(Math.max(1, retentionDays)),
                batchSize,
                maxBatchesPerTick,
                distributedLockProvider == null ? null : distributedLockProvider.getIfAvailable());
    }

    @Bean
    @ConditionalOnMissingBean(RefreshTokenRotator.class)
    RefreshTokenRotator refreshTokenRotator(
            AuthPersistenceMapper mapper,
            PlatformTransactionManager transactionManager,
            AccessTokenSigner accessTokenSigner,
            PositiveIdGenerator idGenerator,
            SecureOpaqueRefreshTokenGenerator refreshTokenGenerator,
            HmacSha256RefreshTokenHasher refreshTokenHasher,
            SessionProjectionOutboxAppender projectionAppender,
            @Qualifier("iamSessionIssuanceClock") Clock clock,
            SessionIssuanceProperties properties) {
        properties.validateEnabled();
        return new TransactionalJdbcRefreshTokenRotator(
                mapper,
                transactionManager,
                accessTokenSigner,
                idGenerator,
                refreshTokenGenerator,
                refreshTokenHasher,
                projectionAppender,
                clock,
                properties);
    }
}
