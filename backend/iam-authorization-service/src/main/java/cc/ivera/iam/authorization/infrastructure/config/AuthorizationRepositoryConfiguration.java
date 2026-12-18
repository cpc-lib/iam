package cc.ivera.iam.authorization.infrastructure.config;

import cc.ivera.iam.authorization.application.port.out.AbacPolicyRepository;
import cc.ivera.iam.authorization.application.port.out.AccessCertificationRepository;
import cc.ivera.iam.authorization.application.port.out.AuthorizationDecisionRecordRepository;
import cc.ivera.iam.authorization.application.port.out.AuthorizationFactRepository;
import cc.ivera.iam.authorization.application.port.out.DataPredicateArtifactRepository;
import cc.ivera.iam.authorization.application.port.out.DataScopeRepository;
import cc.ivera.iam.authorization.application.port.out.FieldPolicyRepository;
import cc.ivera.iam.authorization.application.port.out.FieldReadPlanArtifactRepository;
import cc.ivera.iam.authorization.application.port.out.FieldWritePlanArtifactRepository;
import cc.ivera.iam.authorization.application.port.out.PermissionCodeRepository;
import cc.ivera.iam.authorization.application.port.out.PermissionVersionRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.authorization.application.port.out.ResolvedDataScopeRepository;
import cc.ivera.iam.authorization.application.port.out.ResolvedFieldPolicyRepository;
import cc.ivera.iam.authorization.application.port.out.ResolvedMaskStrategyRepository;
import cc.ivera.iam.authorization.application.port.out.ResourceFieldRepository;
import cc.ivera.iam.authorization.application.port.out.RolePermissionDataScopeRepository;
import cc.ivera.iam.authorization.application.port.out.RolePermissionFieldPolicyRepository;
import cc.ivera.iam.authorization.application.port.out.RolePermissionRepository;
import cc.ivera.iam.authorization.application.port.out.TeamRolePermissionRepository;
import cc.ivera.iam.authorization.application.port.out.TenantPermissionBootstrapRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.InMemoryAuthorizationDecisionRecordRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcAbacPolicyRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcAccessCertificationRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcAuthorizationFactRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcDataPredicateArtifactRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcDataScopeRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcFieldPolicyRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcFieldReadPlanArtifactRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcFieldWritePlanArtifactRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcPermissionCodeRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcPermissionVersionRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcResolvedDataScopeRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcResolvedFieldPolicyRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcResolvedMaskStrategyRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcResourceFieldRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcRolePermissionDataScopeRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcRolePermissionFieldPolicyRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcRolePermissionRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcTeamRolePermissionRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.JdbcTenantPermissionBootstrapRepository;
import cc.ivera.iam.authorization.infrastructure.persistence.mapper.AccessCertificationMapper;
import cc.ivera.iam.authorization.infrastructure.persistence.mapper.AuthorizationArtifactMapper;
import cc.ivera.iam.authorization.infrastructure.persistence.mapper.AuthorizationPersistenceMapper;
import cc.ivera.iam.authorization.infrastructure.persistence.mapper.AuthorizationPolicyMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;

/**
 * 授权服务出站仓储适配器装配：策略、字段/数据范围、权限码与投影制品。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.authorization", name = "enabled", havingValue = "true")
public class AuthorizationRepositoryConfiguration {

    @Bean
    public AuthorizationFactRepository authorizationFactRepository(AuthorizationPolicyMapper mapper) {
        return new JdbcAuthorizationFactRepository(mapper);
    }

    @Bean
    public AuthorizationDecisionRecordRepository authorizationDecisionRecordRepository() {
        return new InMemoryAuthorizationDecisionRecordRepository();
    }

    @Bean
    public RolePermissionRepository rolePermissionRepository(
            AuthorizationPolicyMapper mapper,
            PlatformTransactionManager transactionManager,
            PositiveIdGenerator idGenerator) {
        return new JdbcRolePermissionRepository(mapper, transactionManager, idGenerator);
    }

    @Bean
    public TeamRolePermissionRepository teamRolePermissionRepository(
            AuthorizationPolicyMapper mapper, PlatformTransactionManager transactionManager,
            PositiveIdGenerator idGenerator) {
        return new JdbcTeamRolePermissionRepository(mapper, transactionManager, idGenerator);
    }

    @Bean
    public DataScopeRepository dataScopeRepository(AuthorizationPolicyMapper mapper, PositiveIdGenerator idGenerator) {
        return new JdbcDataScopeRepository(mapper, idGenerator);
    }

    @Bean
    public RolePermissionDataScopeRepository rolePermissionDataScopeRepository(
            AuthorizationPolicyMapper mapper, PlatformTransactionManager transactionManager,
            PositiveIdGenerator idGenerator) {
        return new JdbcRolePermissionDataScopeRepository(mapper, transactionManager, idGenerator);
    }

    @Bean
    public ResourceFieldRepository resourceFieldRepository(
            AuthorizationPolicyMapper mapper, PlatformTransactionManager transactionManager,
            PositiveIdGenerator idGenerator) {
        return new JdbcResourceFieldRepository(mapper, transactionManager, idGenerator);
    }

    @Bean
    public FieldPolicyRepository fieldPolicyRepository(AuthorizationPolicyMapper mapper, PositiveIdGenerator idGenerator) {
        return new JdbcFieldPolicyRepository(mapper, idGenerator);
    }

    @Bean
    public RolePermissionFieldPolicyRepository rolePermissionFieldPolicyRepository(
            AuthorizationPolicyMapper mapper, PlatformTransactionManager transactionManager,
            PositiveIdGenerator idGenerator) {
        return new JdbcRolePermissionFieldPolicyRepository(mapper, transactionManager, idGenerator);
    }

    @Bean
    public PermissionVersionRepository permissionVersionRepository(
            AuthorizationPolicyMapper mapper,
            PositiveIdGenerator idGenerator) {
        return new JdbcPermissionVersionRepository(mapper, idGenerator);
    }

    @Bean
    public AbacPolicyRepository abacPolicyRepository(
            AuthorizationPersistenceMapper mapper, Clock authorizationClock) {
        return new JdbcAbacPolicyRepository(mapper, authorizationClock);
    }

    @Bean
    public PermissionCodeRepository permissionCodeRepository(AuthorizationPolicyMapper mapper) {
        return new JdbcPermissionCodeRepository(mapper);
    }

    @Bean
    public ResolvedFieldPolicyRepository resolvedFieldPolicyRepository(AuthorizationPolicyMapper mapper) {
        return new JdbcResolvedFieldPolicyRepository(mapper);
    }

    @Bean
    public ResolvedMaskStrategyRepository resolvedMaskStrategyRepository(AuthorizationPolicyMapper mapper) {
        return new JdbcResolvedMaskStrategyRepository(mapper, new ObjectMapper());
    }

    @Bean
    public ResolvedDataScopeRepository resolvedDataScopeRepository(AuthorizationPolicyMapper mapper) {
        return new JdbcResolvedDataScopeRepository(mapper);
    }

    @Bean
    public TenantPermissionBootstrapRepository tenantPermissionBootstrapRepository(
            AuthorizationPolicyMapper mapper,
            PlatformTransactionManager transactionManager,
            PositiveIdGenerator idGenerator,
            Clock authorizationClock) {
        return new JdbcTenantPermissionBootstrapRepository(mapper, transactionManager, idGenerator, authorizationClock);
    }

    @Bean
    public DataPredicateArtifactRepository dataPredicateArtifactRepository(AuthorizationArtifactMapper mapper) {
        return new JdbcDataPredicateArtifactRepository(mapper, new ObjectMapper());
    }

    @Bean
    public FieldReadPlanArtifactRepository fieldReadPlanArtifactRepository(AuthorizationArtifactMapper mapper) {
        return new JdbcFieldReadPlanArtifactRepository(mapper, new ObjectMapper());
    }

    @Bean
    public FieldWritePlanArtifactRepository fieldWritePlanArtifactRepository(AuthorizationArtifactMapper mapper) {
        return new JdbcFieldWritePlanArtifactRepository(mapper, new ObjectMapper());
    }

    @Bean
    public AccessCertificationRepository accessCertificationRepository(
            AccessCertificationMapper mapper,
            PositiveIdGenerator idGenerator) {
        return new JdbcAccessCertificationRepository(mapper, idGenerator);
    }
}
