package cc.ivera.iam.identity.infrastructure.config;

import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.identity.application.port.out.RoleRepository;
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
            Clock identityClock) {
        return new CreateRoleUseCase(roleRepository, tenantRepository, idGenerator, identityClock);
    }

    @Bean
    public BindUserRoleUseCase bindUserRoleUseCase(
            UserRoleRepository userRoleRepository,
            UserRepository userRepository,
            RoleRepository roleRepository,
            PositiveIdGenerator idGenerator,
            Clock identityClock,
            SodPolicyUseCase sodPolicyUseCase) {
        return new BindUserRoleUseCase(
                userRoleRepository, userRepository, roleRepository, idGenerator, identityClock, sodPolicyUseCase);
    }

    @Bean
    public UnbindUserRoleUseCase unbindUserRoleUseCase(
            UserRoleRepository userRoleRepository,
            UserRepository userRepository,
            RoleRepository roleRepository) {
        return new UnbindUserRoleUseCase(userRoleRepository, userRepository, roleRepository);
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
    public UpdateRoleMenusUseCase updateRoleMenusUseCase(RoleRepository roleRepository) {
        return new UpdateRoleMenusUseCase(roleRepository);
    }

    @Bean
    public EnableRoleUseCase enableRoleUseCase(RoleRepository roleRepository) {
        return new EnableRoleUseCase(roleRepository);
    }

    @Bean
    public DisableRoleUseCase disableRoleUseCase(RoleRepository roleRepository) {
        return new DisableRoleUseCase(roleRepository);
    }

    @Bean
    public DeleteRoleUseCase deleteRoleUseCase(RoleRepository roleRepository) {
        return new DeleteRoleUseCase(roleRepository);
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
