package cc.ivera.iam.organization.infrastructure.config;

import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.organization.application.port.out.DepartmentMemberDirectoryPort;
import cc.ivera.iam.organization.application.port.out.OrganizationRepository;
import cc.ivera.iam.organization.application.port.out.PositionRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.organization.application.service.CreateOrganizationUseCase;
import cc.ivera.iam.organization.application.service.CreatePositionUseCase;
import cc.ivera.iam.organization.application.service.DeleteOrganizationUseCase;
import cc.ivera.iam.organization.application.service.DeletePositionUseCase;
import cc.ivera.iam.organization.application.service.DisableOrganizationUseCase;
import cc.ivera.iam.organization.application.service.DisablePositionUseCase;
import cc.ivera.iam.organization.application.service.EnableOrganizationUseCase;
import cc.ivera.iam.organization.application.service.EnablePositionUseCase;
import cc.ivera.iam.organization.application.service.GetOrganizationDetailUseCase;
import cc.ivera.iam.organization.application.service.GetOrganizationLeaderChainUseCase;
import cc.ivera.iam.organization.application.service.GetOrganizationTreeUseCase;
import cc.ivera.iam.organization.application.service.GetPositionDetailUseCase;
import cc.ivera.iam.organization.application.service.ListOrganizationMembersUseCase;
import cc.ivera.iam.organization.application.service.ListPositionsUseCase;
import cc.ivera.iam.organization.application.service.UpdateOrganizationUseCase;
import cc.ivera.iam.organization.application.service.UpdatePositionUseCase;
import cc.ivera.iam.organization.application.service.ValidateAssignmentTargetsUseCase;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * 组织与岗位用例装配。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.organization", name = "enabled", havingValue = "true")
public class OrganizationUseCaseConfiguration {

    @Bean
    public CreateOrganizationUseCase createOrganizationUseCase(
            OrganizationRepository organizationRepository,
            PositiveIdGenerator idGenerator,
            Clock organizationClock,
            ObjectProvider<AuditEventRecorder> auditEventRecorderProvider) {
        return new CreateOrganizationUseCase(
                organizationRepository, idGenerator, organizationClock, auditEventRecorderProvider.getIfAvailable());
    }

    @Bean
    public GetOrganizationTreeUseCase getOrganizationTreeUseCase(OrganizationRepository organizationRepository) {
        return new GetOrganizationTreeUseCase(organizationRepository);
    }

    @Bean
    public GetOrganizationDetailUseCase getOrganizationDetailUseCase(OrganizationRepository organizationRepository) {
        return new GetOrganizationDetailUseCase(organizationRepository);
    }

    @Bean
    public GetOrganizationLeaderChainUseCase getOrganizationLeaderChainUseCase(OrganizationRepository organizationRepository) {
        return new GetOrganizationLeaderChainUseCase(organizationRepository);
    }

    @Bean
    public UpdateOrganizationUseCase updateOrganizationUseCase(OrganizationRepository organizationRepository) {
        return new UpdateOrganizationUseCase(organizationRepository);
    }

    @Bean
    public DisableOrganizationUseCase disableOrganizationUseCase(OrganizationRepository organizationRepository) {
        return new DisableOrganizationUseCase(organizationRepository);
    }

    @Bean
    public EnableOrganizationUseCase enableOrganizationUseCase(OrganizationRepository organizationRepository) {
        return new EnableOrganizationUseCase(organizationRepository);
    }

    @Bean
    public ListOrganizationMembersUseCase listOrganizationMembersUseCase(OrganizationRepository organizationRepository) {
        return new ListOrganizationMembersUseCase(organizationRepository);
    }

    @Bean
    public DeleteOrganizationUseCase deleteOrganizationUseCase(
            OrganizationRepository organizationRepository,
            ObjectProvider<AuditEventRecorder> auditEventRecorderProvider) {
        return new DeleteOrganizationUseCase(organizationRepository, auditEventRecorderProvider.getIfAvailable());
    }

    @Bean
    public CreatePositionUseCase createPositionUseCase(
            PositionRepository positionRepository,
            OrganizationRepository organizationRepository,
            PositiveIdGenerator idGenerator,
            Clock organizationClock) {
        return new CreatePositionUseCase(positionRepository, organizationRepository, idGenerator, organizationClock);
    }

    @Bean
    public UpdatePositionUseCase updatePositionUseCase(
            PositionRepository positionRepository,
            OrganizationRepository organizationRepository) {
        return new UpdatePositionUseCase(positionRepository, organizationRepository);
    }

    @Bean
    public DisablePositionUseCase disablePositionUseCase(PositionRepository positionRepository) {
        return new DisablePositionUseCase(positionRepository);
    }

    @Bean
    public EnablePositionUseCase enablePositionUseCase(PositionRepository positionRepository) {
        return new EnablePositionUseCase(positionRepository);
    }

    @Bean
    public ListPositionsUseCase listPositionsUseCase(PositionRepository positionRepository) {
        return new ListPositionsUseCase(positionRepository);
    }

    @Bean
    public GetPositionDetailUseCase getPositionDetailUseCase(PositionRepository positionRepository) {
        return new GetPositionDetailUseCase(positionRepository);
    }

    @Bean
    public DeletePositionUseCase deletePositionUseCase(
            PositionRepository positionRepository,
            DepartmentMemberDirectoryPort departmentMemberDirectoryPort) {
        return new DeletePositionUseCase(positionRepository, departmentMemberDirectoryPort);
    }

    @Bean
    public ValidateAssignmentTargetsUseCase validateAssignmentTargetsUseCase(
            OrganizationRepository organizationRepository,
            PositionRepository positionRepository) {
        return new ValidateAssignmentTargetsUseCase(organizationRepository, positionRepository);
    }
}
