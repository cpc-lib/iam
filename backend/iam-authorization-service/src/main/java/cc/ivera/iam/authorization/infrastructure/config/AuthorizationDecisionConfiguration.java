package cc.ivera.iam.authorization.infrastructure.config;

import cc.ivera.iam.authorization.application.port.out.AbacPolicyRepository;
import cc.ivera.iam.authorization.application.port.out.AuthorizationDecisionRecordRepository;
import cc.ivera.iam.authorization.application.port.out.AuthorizationFactRepository;
import cc.ivera.iam.authorization.application.port.out.AuthorizationPlanCache;
import cc.ivera.iam.authorization.application.port.out.DataPredicateArtifactRepository;
import cc.ivera.iam.authorization.application.port.out.FieldReadPlanArtifactRepository;
import cc.ivera.iam.authorization.application.port.out.FieldWritePlanArtifactRepository;
import cc.ivera.iam.authorization.application.port.out.PermissionCodeRepository;
import cc.ivera.iam.authorization.application.port.out.PermissionVersionRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.authorization.application.port.out.ResolvedDataScopeRepository;
import cc.ivera.iam.authorization.application.port.out.ResolvedFieldPolicyRepository;
import cc.ivera.iam.authorization.application.port.out.ResolvedMaskStrategyRepository;
import cc.ivera.iam.authorization.application.port.out.ShareAclProjectionRepository;
import cc.ivera.iam.authorization.application.service.AuthorizationCheckUseCase;
import cc.ivera.iam.authorization.application.service.ExplainDecisionUseCase;
import cc.ivera.iam.authorization.application.service.PermissionCodeCheckUseCase;
import cc.ivera.iam.authorization.application.service.ResolveEffectivePoliciesUseCase;
import cc.ivera.iam.authorization.domain.model.AuthorizationDecision;
import cc.ivera.iam.authorization.domain.model.AuthorizationResult;
import cc.ivera.iam.authorization.domain.service.DefaultAuthorizationEngine;
import cc.ivera.iam.security.permission.PermissionDecisionClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * 授权判定链路装配：授权检查、权限码校验、决策解释与生效策略解析。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.authorization", name = "enabled", havingValue = "true")
public class AuthorizationDecisionConfiguration {

    @Bean
    public AuthorizationCheckUseCase authorizationCheckUseCase(
            AuthorizationFactRepository factRepository,
            DefaultAuthorizationEngine engine,
            AuthorizationDecisionRecordRepository decisionRecordRepository,
            Clock authorizationClock,
            ObjectProvider<ShareAclProjectionRepository> shareAclProjectionRepository,
            ObjectProvider<AuthorizationPlanCache> authorizationPlanCache,
            ObjectProvider<ResolvedFieldPolicyRepository> resolvedFieldPolicyRepository,
            ObjectProvider<ResolvedDataScopeRepository> resolvedDataScopeRepository,
            ObjectProvider<ResolvedMaskStrategyRepository> resolvedMaskStrategyRepository,
            ObjectProvider<AbacPolicyRepository> abacPolicyRepository) {
        return new AuthorizationCheckUseCase(
                factRepository,
                engine,
                decisionRecordRepository,
                shareAclProjectionRepository.getIfAvailable(),
                authorizationClock,
                authorizationPlanCache.getIfAvailable(),
                resolvedFieldPolicyRepository.getIfAvailable(),
                resolvedDataScopeRepository.getIfAvailable(),
                resolvedMaskStrategyRepository.getIfAvailable(),
                abacPolicyRepository.getIfAvailable());
    }

    @Bean
    public PermissionCodeCheckUseCase permissionCodeCheckUseCase(
            PermissionCodeRepository permissionCodeRepository,
            PermissionVersionRepository permissionVersionRepository,
            AuthorizationCheckUseCase authorizationCheckUseCase,
            AuthorizationDecisionRecordRepository decisionRecordRepository,
            PositiveIdGenerator idGenerator,
            Clock authorizationClock) {
        return new PermissionCodeCheckUseCase(
                permissionCodeRepository,
                permissionVersionRepository,
                authorizationCheckUseCase,
                decisionRecordRepository,
                idGenerator,
                authorizationClock);
    }

    @Bean
    public ExplainDecisionUseCase explainDecisionUseCase(
            AuthorizationDecisionRecordRepository decisionRecordRepository) {
        return new ExplainDecisionUseCase(decisionRecordRepository);
    }

    @Bean
    public ResolveEffectivePoliciesUseCase resolveEffectivePoliciesUseCase(
            AuthorizationCheckUseCase authorizationCheckUseCase,
            ObjectProvider<DataPredicateArtifactRepository> dataPredicateArtifactRepository,
            ObjectProvider<FieldReadPlanArtifactRepository> fieldReadPlanArtifactRepository,
            ObjectProvider<FieldWritePlanArtifactRepository> fieldWritePlanArtifactRepository,
            Clock authorizationClock) {
        return new ResolveEffectivePoliciesUseCase(
                authorizationCheckUseCase,
                dataPredicateArtifactRepository.getIfAvailable(),
                fieldReadPlanArtifactRepository.getIfAvailable(),
                fieldWritePlanArtifactRepository.getIfAvailable(),
                authorizationClock);
    }

    /**
     * In-process {@link PermissionDecisionClient} for iam-authorization-service itself so
     * server-side PEP enforcement never makes a self-HTTP call back into the same Tomcat
     * thread pool (DEF-076).
     */
    @Bean
    public PermissionDecisionClient localPermissionDecisionClient(
            PermissionCodeCheckUseCase permissionCodeCheckUseCase) {
        return command -> {
            AuthorizationResult result = permissionCodeCheckUseCase.check(
                    command.tenantId(),
                    command.subjectId(),
                    command.sessionId(),
                    command.resourceCode(),
                    command.operationCode(),
                    command.resourceInstanceId(),
                    command.requestId(),
                    command.context());
            return result.decision() == AuthorizationDecision.ALLOW
                    ? PermissionDecisionClient.Decision.ALLOW
                    : PermissionDecisionClient.Decision.DENY;
        };
    }
}
