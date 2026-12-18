package cc.ivera.iam.sharing.infrastructure.config;

import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.transaction.SeataTransactionProperties;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.sharing.application.port.out.GuestShareLinkRepository;
import cc.ivera.iam.sharing.application.port.out.ShareAclEventAppender;
import cc.ivera.iam.sharing.application.port.out.ShareAclRepository;
import cc.ivera.iam.sharing.application.port.out.ShareProjectionEpochStore;
import cc.ivera.iam.sharing.application.port.out.ShareRepository;
import cc.ivera.iam.sharing.application.port.out.ShareRevocationSecurityCoordinator;
import cc.ivera.iam.sharing.application.service.CreateShareUseCase;
import cc.ivera.iam.sharing.application.service.GetShareUseCase;
import cc.ivera.iam.sharing.application.service.ListSharesUseCase;
import cc.ivera.iam.sharing.application.service.ManageGuestShareLinkUseCase;
import cc.ivera.iam.sharing.application.service.ReconcileExpiredSharesUseCase;
import cc.ivera.iam.sharing.application.service.ReshareUseCase;
import cc.ivera.iam.sharing.application.service.RevokeShareUseCase;
import cc.ivera.iam.sharing.infrastructure.persistence.JdbcGuestShareLinkRepository;
import cc.ivera.iam.sharing.infrastructure.persistence.JdbcShareAclRepository;
import cc.ivera.iam.sharing.infrastructure.persistence.JdbcShareRepository;
import cc.ivera.iam.common.core.id.TimeOrderedPositiveIdGenerator;
import cc.ivera.iam.sharing.infrastructure.persistence.mapper.GuestShareLinkMapper;
import cc.ivera.iam.sharing.infrastructure.persistence.mapper.SharingPersistenceMapper;
import cc.ivera.iam.sharing.infrastructure.seata.AuthorizationSecurityEpochSynchronizer;
import cc.ivera.iam.sharing.infrastructure.seata.JdbcAuthorizationSecurityEpochSynchronizer;
import cc.ivera.iam.sharing.infrastructure.seata.NoopShareRevocationSecurityCoordinator;
import cc.ivera.iam.sharing.infrastructure.seata.SeataShareRevocationSecurityCoordinator;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.sharing", name = "enabled", havingValue = "true")
@MapperScan(basePackageClasses = SharingPersistenceMapper.class)
public class SharingConfiguration {

    @Bean
    public Clock sharingClock() {
        return Clock.systemUTC();
    }

    @Bean
    public PositiveIdGenerator positiveIdGenerator(
            Clock sharingClock,
            @Value("${iam.sharing.node-id:1}") int nodeId) {
        return new TimeOrderedPositiveIdGenerator(sharingClock, nodeId);
    }

    @Bean
    public ShareRepository shareRepository(SharingPersistenceMapper mapper) {
        return new JdbcShareRepository(mapper);
    }

    @Bean
    public ShareAclRepository shareAclRepository(
            SharingPersistenceMapper mapper, PositiveIdGenerator positiveIdGenerator) {
        return new JdbcShareAclRepository(mapper, positiveIdGenerator);
    }

    @Bean
    public CreateShareUseCase createShareUseCase(
            ShareRepository shareRepository,
            ShareAclRepository shareAclRepository,
            PositiveIdGenerator idGenerator,
            Clock sharingClock,
            ObjectProvider<ShareAclEventAppender> eventAppender,
            ObjectProvider<ShareProjectionEpochStore> epochStore,
            AuditEventRecorder auditEventRecorder) {
        return new CreateShareUseCase(
                shareRepository,
                shareAclRepository,
                idGenerator,
                sharingClock,
                eventAppender.getIfAvailable(),
                epochStore.getIfAvailable(),
                auditEventRecorder);
    }

    @Bean
    public SeataTransactionProperties seataTransactionProperties(
            @Value("${iam.sharing.seata.enabled:false}") boolean enabled,
            @Value("${iam.sharing.seata.mode:AT}") String mode,
            @Value("${iam.sharing.seata.require-global-tx:false}") boolean requireGlobalTx,
            @Value("${spring.application.name:iam-sharing-service}") String applicationId,
            @Value("${iam.sharing.seata.tx-service-group:default_tx_group}") String txServiceGroup) {
        return new SeataTransactionProperties(enabled, mode, requireGlobalTx, applicationId, txServiceGroup);
    }

    @Bean
    @ConditionalOnProperty(prefix = "iam.sharing.seata", name = "enabled", havingValue = "true")
    public AuthorizationSecurityEpochSynchronizer authorizationSecurityEpochSynchronizer(
            SharingPersistenceMapper mapper) {
        return new JdbcAuthorizationSecurityEpochSynchronizer(mapper);
    }

    @Bean
    @ConditionalOnProperty(prefix = "iam.sharing.seata", name = "enabled", havingValue = "true")
    public ShareRevocationSecurityCoordinator seataShareRevocationSecurityCoordinator(
            AuthorizationSecurityEpochSynchronizer epochSynchronizer,
            SeataTransactionProperties seataProperties,
            Clock sharingClock) {
        return new SeataShareRevocationSecurityCoordinator(epochSynchronizer, seataProperties, sharingClock);
    }

    @Bean
    @ConditionalOnMissingBean(ShareRevocationSecurityCoordinator.class)
    public ShareRevocationSecurityCoordinator noopShareRevocationSecurityCoordinator() {
        return new NoopShareRevocationSecurityCoordinator();
    }

    @Bean
    public RevokeShareUseCase revokeShareUseCase(
            ShareRepository shareRepository,
            ShareAclRepository shareAclRepository,
            ObjectProvider<ShareProjectionEpochStore> epochStore,
            ObjectProvider<ShareAclEventAppender> eventAppender,
            ShareRevocationSecurityCoordinator revocationSecurityCoordinator,
            Clock sharingClock,
            AuditEventRecorder auditEventRecorder) {
        return new RevokeShareUseCase(
                shareRepository,
                shareAclRepository,
                epochStore.getIfAvailable(),
                eventAppender.getIfAvailable(),
                revocationSecurityCoordinator,
                sharingClock,
                auditEventRecorder);
    }

    @Bean
    public ReshareUseCase reshareUseCase(
            ShareRepository shareRepository,
            ShareAclRepository shareAclRepository,
            CreateShareUseCase createShareUseCase,
            Clock sharingClock) {
        return new ReshareUseCase(shareRepository, shareAclRepository, createShareUseCase, sharingClock);
    }

    @Bean
    public GetShareUseCase getShareUseCase(
            ShareRepository shareRepository,
            ShareAclRepository shareAclRepository) {
        return new GetShareUseCase(shareRepository, shareAclRepository);
    }

    @Bean
    public GuestShareLinkRepository guestShareLinkRepository(GuestShareLinkMapper mapper) {
        return new JdbcGuestShareLinkRepository(mapper);
    }

    @Bean
    public ManageGuestShareLinkUseCase manageGuestShareLinkUseCase(
            GuestShareLinkRepository guestShareLinkRepository,
            PositiveIdGenerator positiveIdGenerator,
            Clock sharingClock,
            ObjectProvider<AuditEventRecorder> auditEventRecorderProvider) {
        return new ManageGuestShareLinkUseCase(
                guestShareLinkRepository,
                positiveIdGenerator,
                sharingClock,
                auditEventRecorderProvider.getIfAvailable());
    }

    @Bean
    public ListSharesUseCase listSharesUseCase(ShareRepository shareRepository) {
        return new ListSharesUseCase(shareRepository);
    }

    @Bean
    public ReconcileExpiredSharesUseCase reconcileExpiredSharesUseCase(
            ShareRepository shareRepository,
            ShareAclRepository shareAclRepository,
            ObjectProvider<ShareProjectionEpochStore> epochStore,
            ObjectProvider<ShareAclEventAppender> eventAppender,
            ShareRevocationSecurityCoordinator revocationSecurityCoordinator,
            Clock sharingClock) {
        return new ReconcileExpiredSharesUseCase(
                shareRepository,
                shareAclRepository,
                epochStore.getIfAvailable(),
                eventAppender.getIfAvailable(),
                revocationSecurityCoordinator,
                sharingClock);
    }
}
