package cc.ivera.iam.organization.infrastructure.config;

import cc.ivera.iam.organization.application.service.AddTeamMemberUseCase;
import cc.ivera.iam.organization.application.service.AssignTeamRoleUseCase;
import cc.ivera.iam.organization.application.service.CreateOrganizationUseCase;
import cc.ivera.iam.organization.application.service.CreatePositionUseCase;
import cc.ivera.iam.organization.application.service.CreateTeamRoleUseCase;
import cc.ivera.iam.organization.application.service.CreateTeamUseCase;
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
import cc.ivera.iam.organization.application.service.ListTeamRolesUseCase;
import cc.ivera.iam.organization.application.service.ListTeamsUseCase;
import cc.ivera.iam.organization.application.service.MoveTeamUseCase;
import cc.ivera.iam.organization.application.service.RemoveTeamMemberUseCase;
import cc.ivera.iam.organization.application.service.UpdateOrganizationUseCase;
import cc.ivera.iam.organization.application.service.UpdatePositionUseCase;
import cc.ivera.iam.organization.application.service.ValidateAssignmentTargetsUseCase;
import cc.ivera.iam.organization.interfaces.rest.DepartmentController;
import cc.ivera.iam.organization.interfaces.rest.InternalOrganizationController;
import cc.ivera.iam.organization.interfaces.rest.OrganizationController;
import cc.ivera.iam.organization.interfaces.rest.PositionController;
import cc.ivera.iam.organization.interfaces.rest.TeamController;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 组织服务 REST 控制器装配。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.organization", name = "enabled", havingValue = "true")
public class OrganizationControllerConfiguration {

    @Bean
    public OrganizationController organizationController(
            CreateOrganizationUseCase createOrganizationUseCase,
            GetOrganizationTreeUseCase getOrganizationTreeUseCase,
            GetOrganizationDetailUseCase getOrganizationDetailUseCase,
            UpdateOrganizationUseCase updateOrganizationUseCase,
            DisableOrganizationUseCase disableOrganizationUseCase,
            EnableOrganizationUseCase enableOrganizationUseCase,
            ListOrganizationMembersUseCase listOrganizationMembersUseCase,
            DeleteOrganizationUseCase deleteOrganizationUseCase) {
        return new OrganizationController(
                createOrganizationUseCase,
                getOrganizationTreeUseCase,
                getOrganizationDetailUseCase,
                updateOrganizationUseCase,
                disableOrganizationUseCase,
                enableOrganizationUseCase,
                listOrganizationMembersUseCase,
                deleteOrganizationUseCase);
    }

    @Bean
    public DepartmentController departmentController(
            CreateOrganizationUseCase createOrganizationUseCase,
            GetOrganizationTreeUseCase getOrganizationTreeUseCase,
            GetOrganizationDetailUseCase getOrganizationDetailUseCase,
            UpdateOrganizationUseCase updateOrganizationUseCase,
            DisableOrganizationUseCase disableOrganizationUseCase,
            EnableOrganizationUseCase enableOrganizationUseCase,
            ListOrganizationMembersUseCase listOrganizationMembersUseCase) {
        return new DepartmentController(
                createOrganizationUseCase,
                getOrganizationTreeUseCase,
                getOrganizationDetailUseCase,
                updateOrganizationUseCase,
                disableOrganizationUseCase,
                enableOrganizationUseCase,
                listOrganizationMembersUseCase);
    }

    @Bean
    public PositionController positionController(
            CreatePositionUseCase createPositionUseCase,
            UpdatePositionUseCase updatePositionUseCase,
            DisablePositionUseCase disablePositionUseCase,
            EnablePositionUseCase enablePositionUseCase,
            ListPositionsUseCase listPositionsUseCase,
            GetPositionDetailUseCase getPositionDetailUseCase,
            DeletePositionUseCase deletePositionUseCase) {
        return new PositionController(
                createPositionUseCase,
                updatePositionUseCase,
                disablePositionUseCase,
                enablePositionUseCase,
                listPositionsUseCase,
                getPositionDetailUseCase,
                deletePositionUseCase);
    }

    @Bean
    public TeamController teamController(
            CreateTeamUseCase createTeamUseCase,
            MoveTeamUseCase moveTeamUseCase,
            AddTeamMemberUseCase addTeamMemberUseCase,
            RemoveTeamMemberUseCase removeTeamMemberUseCase,
            CreateTeamRoleUseCase createTeamRoleUseCase,
            AssignTeamRoleUseCase assignTeamRoleUseCase,
            ListTeamsUseCase listTeamsUseCase,
            ListTeamRolesUseCase listTeamRolesUseCase) {
        return new TeamController(
                createTeamUseCase,
                moveTeamUseCase,
                addTeamMemberUseCase,
                removeTeamMemberUseCase,
                createTeamRoleUseCase,
                assignTeamRoleUseCase,
                listTeamsUseCase,
                listTeamRolesUseCase);
    }

    @Bean
    public InternalOrganizationController internalOrganizationController(
            GetOrganizationLeaderChainUseCase getOrganizationLeaderChainUseCase,
            AssignTeamRoleUseCase assignTeamRoleUseCase,
            ValidateAssignmentTargetsUseCase validateAssignmentTargetsUseCase) {
        return new InternalOrganizationController(
                getOrganizationLeaderChainUseCase, assignTeamRoleUseCase, validateAssignmentTargetsUseCase);
    }
}
