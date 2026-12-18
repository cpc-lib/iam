package cc.ivera.iam.identity.infrastructure.config;

import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
import cc.ivera.iam.identity.application.port.out.TenantGovernanceConfigRepository;
import cc.ivera.iam.identity.application.port.out.TenantMenuEntitlementRepository;
import cc.ivera.iam.identity.application.port.out.TenantPermissionProvisioningPort;
import cc.ivera.iam.identity.application.port.out.TenantRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.application.port.out.UserRoleRepository;
import cc.ivera.iam.identity.application.service.BindUserRoleUseCase;
import cc.ivera.iam.identity.application.service.CreateRoleUseCase;
import cc.ivera.iam.identity.application.service.DeleteRoleUseCase;
import cc.ivera.iam.identity.application.service.DisableRoleUseCase;
import cc.ivera.iam.identity.application.service.EnableRoleUseCase;
import cc.ivera.iam.identity.application.service.GetRoleMenusUseCase;
import cc.ivera.iam.identity.application.service.GetRoleUsersUseCase;
import cc.ivera.iam.identity.application.service.ListRolesUseCase;
import cc.ivera.iam.identity.application.service.SodPolicyUseCase;
import cc.ivera.iam.identity.application.service.UnbindUserRoleUseCase;
import cc.ivera.iam.identity.application.service.UpdateRoleMenusUseCase;
import cc.ivera.iam.identity.interfaces.http.RoleController;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * Role catalogue and role binding use cases plus the role REST controller of the identity service.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.identity", name = "enabled", havingValue = "true")
public class IdentityRoleConfiguration {

    @Bean
    public CreateRoleUseCase createRoleUseCase(
            RoleRepository roleRepository,
            TenantRepository tenantRepository,
            PositiveIdGenerator idGenerator,
            Clock identityClock,
            @Value("${iam.platform.root-tenant-id}") long rootTenantId,
            AuditEventRecorder auditEventRecorder,
            ObjectProvider<TenantGovernanceConfigRepository> tenantGovernanceConfigRepositoryProvider) {
        return new CreateRoleUseCase(
                roleRepository, tenantRepository, idGenerator, identityClock, rootTenantId,
                auditEventRecorder, tenantGovernanceConfigRepositoryProvider.getIfAvailable());
    }

    @Bean
    public BindUserRoleUseCase bindUserRoleUseCase(
            UserRoleRepository userRoleRepository,
            UserRepository userRepository,
            RoleRepository roleRepository,
            PositiveIdGenerator idGenerator,
            Clock identityClock,
            SodPolicyUseCase sodPolicyUseCase,
            @Value("${iam.platform.root-tenant-id}") long rootTenantId,
            AuditEventRecorder auditEventRecorder) {
        return new BindUserRoleUseCase(
                userRoleRepository, userRepository, roleRepository, idGenerator, identityClock,
                sodPolicyUseCase, rootTenantId, auditEventRecorder);
    }

    @Bean
    public UnbindUserRoleUseCase unbindUserRoleUseCase(
            UserRoleRepository userRoleRepository,
            UserRepository userRepository,
            RoleRepository roleRepository,
            AuditEventRecorder auditEventRecorder) {
        return new UnbindUserRoleUseCase(userRoleRepository, userRepository, roleRepository, auditEventRecorder);
    }

    @Bean
    public ListRolesUseCase listRolesUseCase(RoleRepository roleRepository) {
        return new ListRolesUseCase(roleRepository);
    }

    @Bean
    public GetRoleMenusUseCase getRoleMenusUseCase(RoleRepository roleRepository) {
        return new GetRoleMenusUseCase(roleRepository);
    }

    @Bean
    public UpdateRoleMenusUseCase updateRoleMenusUseCase(
            RoleRepository roleRepository,
            ObjectProvider<TenantMenuEntitlementRepository> entitlementRepositoryProvider,
            @Value("${iam.platform.root-tenant-id:0}") long rootTenantId) {
        return new UpdateRoleMenusUseCase(
                roleRepository, entitlementRepositoryProvider.getIfAvailable(), rootTenantId);
    }

    @Bean
    public EnableRoleUseCase enableRoleUseCase(RoleRepository roleRepository) {
        return new EnableRoleUseCase(roleRepository);
    }

    @Bean
    public DisableRoleUseCase disableRoleUseCase(
            RoleRepository roleRepository,
            TenantPermissionProvisioningPort tenantPermissionProvisioningPort,
            AuditEventRecorder auditEventRecorder) {
        return new DisableRoleUseCase(roleRepository, tenantPermissionProvisioningPort, auditEventRecorder);
    }

    @Bean
    public DeleteRoleUseCase deleteRoleUseCase(
            RoleRepository roleRepository,
            TenantPermissionProvisioningPort tenantPermissionProvisioningPort,
            AuditEventRecorder auditEventRecorder) {
        return new DeleteRoleUseCase(roleRepository, tenantPermissionProvisioningPort, auditEventRecorder);
    }

    @Bean
    public GetRoleUsersUseCase getRoleUsersUseCase(UserRepository userRepository) {
        return new GetRoleUsersUseCase(userRepository);
    }

    @Bean
    public RoleController roleController(
            CreateRoleUseCase createRoleUseCase,
            BindUserRoleUseCase bindUserRoleUseCase,
            ListRolesUseCase listRolesUseCase,
            GetRoleMenusUseCase getRoleMenusUseCase,
            UpdateRoleMenusUseCase updateRoleMenusUseCase,
            EnableRoleUseCase enableRoleUseCase,
            DisableRoleUseCase disableRoleUseCase,
            DeleteRoleUseCase deleteRoleUseCase,
            GetRoleUsersUseCase getRoleUsersUseCase,
            UnbindUserRoleUseCase unbindUserRoleUseCase,
            UserRepository userRepository) {
        return new RoleController(
                createRoleUseCase,
                bindUserRoleUseCase,
                listRolesUseCase,
                getRoleMenusUseCase,
                updateRoleMenusUseCase,
                enableRoleUseCase,
                disableRoleUseCase,
                deleteRoleUseCase,
                getRoleUsersUseCase,
                unbindUserRoleUseCase,
                userRepository);
    }
}
