package cc.ivera.iam.identity.infrastructure.config;

import cc.ivera.iam.identity.application.port.out.MenuRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.TenantPermissionProvisioningPort;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.application.port.out.UserSessionRevocationPort;
import cc.ivera.iam.identity.application.service.DisableTenantUseCase;
import cc.ivera.iam.identity.application.service.EnableTenantUseCase;
import cc.ivera.iam.identity.application.service.ListTenantsUseCase;
import cc.ivera.iam.identity.application.service.TenantBootstrapUseCase;
import cc.ivera.iam.identity.application.service.UpdateTenantUseCase;
import cc.ivera.iam.identity.interfaces.http.TenantController;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Tenant lifecycle and tenant bootstrap use cases plus the tenant REST controller of the identity service.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class IdentityTenantConfiguration {

    @Bean
    public TenantBootstrapUseCase tenantBootstrapUseCase(
            TenantRepository tenantRepository,
            UserRepository userRepository,
            RoleRepository roleRepository,
            UserRoleRepository userRoleRepository,
            MenuRepository menuRepository,
            TenantPermissionProvisioningPort tenantPermissionProvisioningPort,
            PositiveIdGenerator idGenerator,
            Clock identityClock) {
        return new TenantBootstrapUseCase(
                tenantRepository,
                userRepository,
                roleRepository,
                userRoleRepository,
                menuRepository,
                tenantPermissionProvisioningPort,
                idGenerator,
                identityClock);
    }

    @Bean
    public ListTenantsUseCase listTenantsUseCase(TenantRepository tenantRepository) {
        return new ListTenantsUseCase(tenantRepository);
    }

    @Bean
    public EnableTenantUseCase enableTenantUseCase(TenantRepository tenantRepository) {
        return new EnableTenantUseCase(tenantRepository);
    }

    @Bean
    public DisableTenantUseCase disableTenantUseCase(
            TenantRepository tenantRepository,
            UserSessionRevocationPort userSessionRevocationPort) {
        return new DisableTenantUseCase(tenantRepository, userSessionRevocationPort);
    }

    @Bean
    public UpdateTenantUseCase updateTenantUseCase(TenantRepository tenantRepository) {
        return new UpdateTenantUseCase(tenantRepository);
    }

    @Bean
    public TenantController tenantController(
            TenantBootstrapUseCase tenantBootstrapUseCase,
            ListTenantsUseCase listTenantsUseCase,
            EnableTenantUseCase enableTenantUseCase,
            DisableTenantUseCase disableTenantUseCase,
            UpdateTenantUseCase updateTenantUseCase,
            TenantRepository tenantRepository,
            UserRepository userRepository) {
        return new TenantController(
                tenantBootstrapUseCase,
                listTenantsUseCase,
                enableTenantUseCase,
                disableTenantUseCase,
                updateTenantUseCase,
                tenantRepository,
                userRepository);
    }
}
