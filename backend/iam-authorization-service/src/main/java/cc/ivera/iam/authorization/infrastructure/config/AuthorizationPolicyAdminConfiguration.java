package cc.ivera.iam.authorization.infrastructure.config;

import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.authorization.application.port.out.AbacPolicyRepository;
import cc.ivera.iam.authorization.application.port.out.AccessCertificationRepository;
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
import cc.ivera.iam.authorization.application.service.AccessCertificationUseCase;
import cc.ivera.iam.authorization.application.service.BootstrapTenantPermissionsUseCase;
import cc.ivera.iam.authorization.application.service.BumpTenantPermissionVersionUseCase;
import cc.ivera.iam.authorization.application.service.CreateDataScopeUseCase;
import cc.ivera.iam.authorization.application.service.CreateFieldPolicyUseCase;
import cc.ivera.iam.authorization.application.service.ListDataScopesUseCase;
import cc.ivera.iam.authorization.application.service.ListFieldPoliciesUseCase;
import cc.ivera.iam.authorization.application.service.ListResourceFieldsUseCase;
import cc.ivera.iam.authorization.application.service.ManageDataScopeUseCase;
import cc.ivera.iam.authorization.application.service.ManageFieldPolicyUseCase;
import cc.ivera.iam.authorization.application.service.PermissionCatalogUseCase;
import cc.ivera.iam.authorization.application.service.RegisterPermissionCatalogUseCase;
import cc.ivera.iam.authorization.application.service.ReplaceResourceFieldsUseCase;
import cc.ivera.iam.authorization.application.service.ReplaceRolePermissionDataScopesUseCase;
import cc.ivera.iam.authorization.application.service.ReplaceRolePermissionFieldPoliciesUseCase;
import cc.ivera.iam.authorization.application.service.ReplaceRolePermissionsUseCase;
import cc.ivera.iam.authorization.application.service.ReplaceTeamRolePermissionsUseCase;
import cc.ivera.iam.authorization.application.service.SyncTenantEntitlementPermissionsUseCase;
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
            ObjectProvider<AuthorizationPlanCache> authorizationPlanCache,
            AuditEventRecorder auditEventRecorder) {
        return new AbacPolicyUseCase(
                abacPolicyRepository,
                idGenerator,
                authorizationClock,
                permissionVersionRepository,
                authorizationPlanCache.getIfAvailable(),
                auditEventRecorder);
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
            ObjectProvider<AuthorizationPlanCache> authorizationPlanCache,
            AuditEventRecorder auditEventRecorder) {
        return new ReplaceRolePermissionsUseCase(
                rolePermissionRepository, permissionVersionRepository,
                authorizationPlanCache.getIfAvailable(), auditEventRecorder);
    }

    @Bean
    public PermissionCatalogUseCase permissionCatalogUseCase(RolePermissionRepository rolePermissionRepository) {
        return new PermissionCatalogUseCase(rolePermissionRepository);
    }

    @Bean
    public BumpTenantPermissionVersionUseCase bumpTenantPermissionVersionUseCase(
            PermissionVersionRepository permissionVersionRepository,
            ObjectProvider<AuthorizationPlanCache> authorizationPlanCache) {
        return new BumpTenantPermissionVersionUseCase(
                permissionVersionRepository, authorizationPlanCache.getIfAvailable());
    }

    @Bean
    public SyncTenantEntitlementPermissionsUseCase syncTenantEntitlementPermissionsUseCase(
            TenantPermissionBootstrapRepository tenantPermissionBootstrapRepository,
            ObjectProvider<AuthorizationPlanCache> authorizationPlanCache) {
        return new SyncTenantEntitlementPermissionsUseCase(
                tenantPermissionBootstrapRepository, authorizationPlanCache.getIfAvailable());
    }

    @Bean
    public RegisterPermissionCatalogUseCase registerPermissionCatalogUseCase(
            TenantPermissionBootstrapRepository tenantPermissionBootstrapRepository) {
        return new RegisterPermissionCatalogUseCase(tenantPermissionBootstrapRepository);
    }

    @Bean
    public AccessCertificationUseCase accessCertificationUseCase(
            AccessCertificationRepository accessCertificationRepository,
            PermissionVersionRepository permissionVersionRepository,
            ObjectProvider<AuthorizationPlanCache> authorizationPlanCache,
            PositiveIdGenerator idGenerator,
            Clock authorizationClock,
            AuditEventRecorder auditEventRecorder) {
        return new AccessCertificationUseCase(
                accessCertificationRepository,
                permissionVersionRepository,
                authorizationPlanCache.getIfAvailable(),
                idGenerator,
                authorizationClock,
                auditEventRecorder);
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
    public ManageDataScopeUseCase manageDataScopeUseCase(
            DataScopeRepository dataScopeRepository,
            PermissionVersionRepository permissionVersionRepository,
            ObjectProvider<AuthorizationPlanCache> authorizationPlanCache,
            ObjectProvider<AuditEventRecorder> auditEventRecorder) {
        return new ManageDataScopeUseCase(
                dataScopeRepository,
                permissionVersionRepository,
                authorizationPlanCache.getIfAvailable(),
                auditEventRecorder.getIfAvailable());
    }

    @Bean
    public ListDataScopesUseCase listDataScopesUseCase(DataScopeRepository dataScopeRepository) {
        return new ListDataScopesUseCase(dataScopeRepository);
    }

    @Bean
    public ListFieldPoliciesUseCase listFieldPoliciesUseCase(FieldPolicyRepository fieldPolicyRepository) {
        return new ListFieldPoliciesUseCase(fieldPolicyRepository);
    }

    @Bean
    public ManageFieldPolicyUseCase manageFieldPolicyUseCase(
            FieldPolicyRepository fieldPolicyRepository,
            PermissionVersionRepository permissionVersionRepository,
            ObjectProvider<AuthorizationPlanCache> authorizationPlanCache,
            ObjectProvider<AuditEventRecorder> auditEventRecorder) {
        return new ManageFieldPolicyUseCase(
                fieldPolicyRepository,
                permissionVersionRepository,
                authorizationPlanCache.getIfAvailable(),
                auditEventRecorder.getIfAvailable());
    }

    @Bean
    public ListResourceFieldsUseCase listResourceFieldsUseCase(ResourceFieldRepository resourceFieldRepository) {
        return new ListResourceFieldsUseCase(resourceFieldRepository);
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
