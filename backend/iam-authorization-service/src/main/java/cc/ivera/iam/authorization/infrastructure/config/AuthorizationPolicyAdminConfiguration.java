package cc.ivera.iam.authorization.infrastructure.config;

import cc.ivera.iam.authorization.application.port.out.AbacPolicyRepository;
import cc.ivera.iam.authorization.application.port.out.AuthorizationPlanCache;
import cc.ivera.iam.authorization.application.port.out.DataScopeRepository;
import cc.ivera.iam.authorization.application.port.out.FieldPolicyRepository;
import cc.ivera.iam.authorization.application.port.out.PermissionVersionRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.authorization.application.port.out.ResourceFieldRepository;
import cc.ivera.iam.authorization.application.port.out.RolePermissionDataScopeRepository;
import cc.ivera.iam.authorization.application.port.out.RolePermissionFieldPolicyRepository;
import cc.ivera.iam.authorization.application.port.out.RolePermissionRepository;
import cc.ivera.iam.authorization.application.port.out.TeamRolePermissionRepository;
import cc.ivera.iam.authorization.application.port.out.TenantPermissionBootstrapRepository;
import cc.ivera.iam.authorization.application.service.AbacPolicyUseCase;
import cc.ivera.iam.authorization.application.service.BootstrapTenantPermissionsUseCase;
import cc.ivera.iam.authorization.application.service.CreateDataScopeUseCase;
import cc.ivera.iam.authorization.application.service.CreateFieldPolicyUseCase;
import cc.ivera.iam.authorization.application.service.ReplaceResourceFieldsUseCase;
import cc.ivera.iam.authorization.application.service.ReplaceRolePermissionDataScopesUseCase;
import cc.ivera.iam.authorization.application.service.ReplaceRolePermissionFieldPoliciesUseCase;
import cc.ivera.iam.authorization.application.service.ReplaceRolePermissionsUseCase;
import cc.ivera.iam.authorization.application.service.ReplaceTeamRolePermissionsUseCase;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * 授权策略维护类用例装配：ABAC 策略、租户权限初始化与角色/团队权限替换。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.authorization", name = "enabled", havingValue = "true")
public class AuthorizationPolicyAdminConfiguration {

    @Bean
    public AbacPolicyUseCase abacPolicyUseCase(
            AbacPolicyRepository abacPolicyRepository,
            PositiveIdGenerator idGenerator,
            Clock authorizationClock,
            PermissionVersionRepository permissionVersionRepository,
            ObjectProvider<AuthorizationPlanCache> authorizationPlanCache) {
        return new AbacPolicyUseCase(
                abacPolicyRepository,
                idGenerator,
                authorizationClock,
                permissionVersionRepository,
                authorizationPlanCache.getIfAvailable());
    }

    @Bean
    public BootstrapTenantPermissionsUseCase bootstrapTenantPermissionsUseCase(
            TenantPermissionBootstrapRepository tenantPermissionBootstrapRepository,
            ObjectProvider<AuthorizationPlanCache> authorizationPlanCache) {
        return new BootstrapTenantPermissionsUseCase(
                tenantPermissionBootstrapRepository,
                authorizationPlanCache.getIfAvailable());
    }

    @Bean
    public ReplaceRolePermissionsUseCase replaceRolePermissionsUseCase(
            RolePermissionRepository rolePermissionRepository,
            PermissionVersionRepository permissionVersionRepository,
            ObjectProvider<AuthorizationPlanCache> authorizationPlanCache) {
        return new ReplaceRolePermissionsUseCase(
                rolePermissionRepository, permissionVersionRepository,
                authorizationPlanCache.getIfAvailable());
    }

    @Bean
    public ReplaceTeamRolePermissionsUseCase replaceTeamRolePermissionsUseCase(
            TeamRolePermissionRepository teamRolePermissionRepository,
            PermissionVersionRepository permissionVersionRepository,
            ObjectProvider<AuthorizationPlanCache> authorizationPlanCache) {
        return new ReplaceTeamRolePermissionsUseCase(
                teamRolePermissionRepository, permissionVersionRepository,
                authorizationPlanCache.getIfAvailable());
    }

    @Bean
    public CreateDataScopeUseCase createDataScopeUseCase(DataScopeRepository dataScopeRepository) {
        return new CreateDataScopeUseCase(dataScopeRepository);
    }

    @Bean
    public ReplaceRolePermissionDataScopesUseCase replaceRolePermissionDataScopesUseCase(
            RolePermissionDataScopeRepository rolePermissionDataScopeRepository,
            PermissionVersionRepository permissionVersionRepository,
            ObjectProvider<AuthorizationPlanCache> authorizationPlanCache) {
        return new ReplaceRolePermissionDataScopesUseCase(
                rolePermissionDataScopeRepository, permissionVersionRepository,
                authorizationPlanCache.getIfAvailable());
    }

    @Bean
    public ReplaceResourceFieldsUseCase replaceResourceFieldsUseCase(
            ResourceFieldRepository resourceFieldRepository,
            PermissionVersionRepository permissionVersionRepository,
            ObjectProvider<AuthorizationPlanCache> authorizationPlanCache) {
        return new ReplaceResourceFieldsUseCase(
                resourceFieldRepository,
                permissionVersionRepository,
                authorizationPlanCache.getIfAvailable());
    }

    @Bean
    public CreateFieldPolicyUseCase createFieldPolicyUseCase(FieldPolicyRepository fieldPolicyRepository) {
        return new CreateFieldPolicyUseCase(fieldPolicyRepository);
    }

    @Bean
    public ReplaceRolePermissionFieldPoliciesUseCase replaceRolePermissionFieldPoliciesUseCase(
            RolePermissionFieldPolicyRepository rolePermissionFieldPolicyRepository,
            PermissionVersionRepository permissionVersionRepository,
            ObjectProvider<AuthorizationPlanCache> authorizationPlanCache) {
        return new ReplaceRolePermissionFieldPoliciesUseCase(
                rolePermissionFieldPolicyRepository, permissionVersionRepository,
                authorizationPlanCache.getIfAvailable());
    }
}
