package cc.ivera.iam.identity.infrastructure.config;

import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.LoginProjectionOutboxPort;
import cc.ivera.iam.identity.application.port.out.PlatformMenuRepository;
import cc.ivera.iam.identity.application.port.out.TenantGovernanceConfigRepository;
import cc.ivera.iam.identity.application.port.out.TenantMenuEntitlementRepository;
import cc.ivera.iam.identity.application.port.out.TenantOffboardingRepository;
import cc.ivera.iam.identity.application.port.out.TenantPackageRepository;
import cc.ivera.iam.identity.application.port.out.TenantPermissionProvisioningPort;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserInvitationRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserSessionRevocationPort;
import cc.ivera.iam.identity.application.service.AssignTenantMenusUseCase;
import cc.ivera.iam.identity.application.service.ManagePlatformMenuCatalogUseCase;
import cc.ivera.iam.identity.application.service.ManageTenantGovernanceConfigUseCase;
import cc.ivera.iam.identity.application.service.ManageTenantOffboardingUseCase;
import cc.ivera.iam.identity.application.service.ManageTenantPackageUseCase;
import cc.ivera.iam.identity.application.service.ManageUserInvitationUseCase;
import cc.ivera.iam.identity.application.service.SyncTenantPackageUseCase;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcPlatformMenuRepository;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcTenantGovernanceConfigRepository;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcTenantMenuEntitlementRepository;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcTenantOffboardingRepository;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcTenantPackageRepository;
import cc.ivera.iam.identity.infrastructure.persistence.JdbcUserInvitationRepository;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.PlatformGovernanceMapper;
import cc.ivera.iam.identity.interfaces.http.PlatformAdminGuard;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;

/**
 * SPEC 48, DEF-172 & DEF-173 ④: Platform master menu catalog, tenant packages, cross-tenant menu
 * entitlement, package batch sync, tenant security policy / hard quota / offboarding, and user invitations.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class PlatformGovernanceConfiguration {

    @Bean
    public PlatformMenuRepository platformMenuRepository(PlatformGovernanceMapper mapper) {
        return new JdbcPlatformMenuRepository(mapper);
    }

    @Bean
    public TenantPackageRepository tenantPackageRepository(
            PlatformGovernanceMapper mapper,
            PositiveIdGenerator positiveIdGenerator) {
        return new JdbcTenantPackageRepository(mapper, positiveIdGenerator);
    }

    @Bean
    public TenantMenuEntitlementRepository tenantMenuEntitlementRepository(
            PlatformGovernanceMapper mapper,
            PositiveIdGenerator positiveIdGenerator,
            ObjectProvider<PlatformTransactionManager> transactionManagerProvider) {
        return new JdbcTenantMenuEntitlementRepository(
                mapper, positiveIdGenerator, transactionManagerProvider.getIfAvailable());
    }

    @Bean
    public TenantGovernanceConfigRepository tenantGovernanceConfigRepository(PlatformGovernanceMapper mapper) {
        return new JdbcTenantGovernanceConfigRepository(mapper);
    }

    @Bean
    public TenantOffboardingRepository tenantOffboardingRepository(
            PlatformGovernanceMapper mapper,
            ObjectProvider<cc.ivera.iam.outbox.OutboxWriter> outboxWriterProvider,
            PositiveIdGenerator positiveIdGenerator) {
        return new JdbcTenantOffboardingRepository(
                mapper, outboxWriterProvider.getIfAvailable(), positiveIdGenerator);
    }

    @Bean
    public UserInvitationRepository userInvitationRepository(PlatformGovernanceMapper mapper) {
        return new JdbcUserInvitationRepository(mapper);
    }

    @Bean
    public ManagePlatformMenuCatalogUseCase managePlatformMenuCatalogUseCase(
            PlatformMenuRepository platformMenuRepository,
            PositiveIdGenerator positiveIdGenerator,
            Clock identityClock) {
        return new ManagePlatformMenuCatalogUseCase(platformMenuRepository, positiveIdGenerator, identityClock);
    }

    @Bean
    public ManageTenantPackageUseCase manageTenantPackageUseCase(
            TenantPackageRepository tenantPackageRepository,
            PlatformMenuRepository platformMenuRepository,
            PositiveIdGenerator positiveIdGenerator,
            Clock identityClock) {
        return new ManageTenantPackageUseCase(
                tenantPackageRepository, platformMenuRepository, positiveIdGenerator, identityClock);
    }

    @Bean
    public AssignTenantMenusUseCase assignTenantMenusUseCase(
            TenantMenuEntitlementRepository tenantMenuEntitlementRepository,
            PlatformMenuRepository platformMenuRepository,
            TenantPackageRepository tenantPackageRepository,
            PositiveIdGenerator positiveIdGenerator,
            Clock identityClock,
            @Value("${iam.platform.root-tenant-id:0}") long rootTenantId,
            AuditEventRecorder auditEventRecorder,
            ObjectProvider<TenantPermissionProvisioningPort> permissionProvisioningPortProvider) {
        return new AssignTenantMenusUseCase(
                tenantMenuEntitlementRepository,
                platformMenuRepository,
                tenantPackageRepository,
                positiveIdGenerator,
                identityClock,
                rootTenantId,
                auditEventRecorder,
                permissionProvisioningPortProvider.getIfAvailable());
    }

    @Bean
    public SyncTenantPackageUseCase syncTenantPackageUseCase(
            TenantPackageRepository tenantPackageRepository,
            PlatformMenuRepository platformMenuRepository,
            TenantMenuEntitlementRepository tenantMenuEntitlementRepository,
            AssignTenantMenusUseCase assignTenantMenusUseCase,
            @Value("${iam.platform.root-tenant-id:0}") long rootTenantId,
            Clock identityClock,
            AuditEventRecorder auditEventRecorder) {
        return new SyncTenantPackageUseCase(
                tenantPackageRepository,
                platformMenuRepository,
                tenantMenuEntitlementRepository,
                assignTenantMenusUseCase,
                rootTenantId,
                identityClock,
                auditEventRecorder);
    }

    @Bean
    public ManageTenantGovernanceConfigUseCase manageTenantGovernanceConfigUseCase(
            TenantGovernanceConfigRepository tenantGovernanceConfigRepository,
            TenantMenuEntitlementRepository tenantMenuEntitlementRepository,
            Clock identityClock,
            AuditEventRecorder auditEventRecorder) {
        return new ManageTenantGovernanceConfigUseCase(
                tenantGovernanceConfigRepository,
                tenantMenuEntitlementRepository,
                identityClock,
                auditEventRecorder);
    }

    @Bean
    public ManageTenantOffboardingUseCase manageTenantOffboardingUseCase(
            TenantOffboardingRepository tenantOffboardingRepository,
            TenantRepository tenantRepository,
            TenantGovernanceConfigRepository tenantGovernanceConfigRepository,
            ObjectProvider<UserSessionRevocationPort> sessionRevocationPortProvider,
            LoginProjectionOutboxPort loginProjectionOutboxPort,
            PositiveIdGenerator positiveIdGenerator,
            @Value("${iam.platform.root-tenant-id:0}") long rootTenantId,
            Clock identityClock,
            AuditEventRecorder auditEventRecorder) {
        return new ManageTenantOffboardingUseCase(
                tenantOffboardingRepository,
                tenantRepository,
                tenantGovernanceConfigRepository,
                sessionRevocationPortProvider.getIfAvailable(),
                loginProjectionOutboxPort,
                positiveIdGenerator,
                rootTenantId,
                identityClock,
                auditEventRecorder);
    }

    @Bean
    public ManageUserInvitationUseCase manageUserInvitationUseCase(
            UserInvitationRepository userInvitationRepository,
            UserRepository userRepository,
            TenantRepository tenantRepository,
            LoginProjectionOutboxPort loginProjectionOutboxPort,
            PositiveIdGenerator positiveIdGenerator,
            Clock identityClock,
            AuditEventRecorder auditEventRecorder) {
        return new ManageUserInvitationUseCase(
                userInvitationRepository,
                userRepository,
                tenantRepository,
                loginProjectionOutboxPort,
                positiveIdGenerator,
                identityClock,
                auditEventRecorder);
    }

    @Bean
    public PlatformAdminGuard platformAdminGuard(
            UserRepository userRepository,
            @Value("${iam.platform.root-tenant-id:0}") long rootTenantId) {
        return new PlatformAdminGuard(userRepository, rootTenantId);
    }
}
