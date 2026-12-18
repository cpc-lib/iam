package cc.ivera.iam.organization.infrastructure.config;

import cc.ivera.iam.organization.application.port.out.OrganizationRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.organization.application.port.out.TeamMemberRepository;
import cc.ivera.iam.organization.application.port.out.TeamMemberRoleRepository;
import cc.ivera.iam.organization.application.port.out.TeamRepository;
import cc.ivera.iam.organization.application.port.out.TeamRoleRepository;
import cc.ivera.iam.organization.application.service.AddTeamMemberUseCase;
import cc.ivera.iam.organization.application.service.AssignTeamRoleUseCase;
import cc.ivera.iam.organization.application.service.CreateTeamRoleUseCase;
import cc.ivera.iam.organization.application.service.CreateTeamUseCase;
import cc.ivera.iam.organization.application.service.ListTeamRolesUseCase;
import cc.ivera.iam.organization.application.service.ListTeamsUseCase;
import cc.ivera.iam.organization.application.service.MoveTeamUseCase;
import cc.ivera.iam.organization.application.service.RemoveTeamMemberUseCase;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

/**
 * 团队与团队成员角色用例装配。
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "iam.organization", name = "enabled", havingValue = "true")
public class OrganizationTeamUseCaseConfiguration {

    @Bean
    public CreateTeamUseCase createTeamUseCase(
            TeamRepository teamRepository,
            OrganizationRepository organizationRepository,
            PositiveIdGenerator idGenerator,
            Clock organizationClock) {
        return new CreateTeamUseCase(teamRepository, organizationRepository, idGenerator, organizationClock);
    }

    @Bean
    public AddTeamMemberUseCase addTeamMemberUseCase(
            TeamMemberRepository teamMemberRepository,
            TeamRepository teamRepository,
            PositiveIdGenerator idGenerator,
            Clock organizationClock) {
        return new AddTeamMemberUseCase(teamMemberRepository, teamRepository, idGenerator, organizationClock);
    }

    @Bean
    public MoveTeamUseCase moveTeamUseCase(TeamRepository teamRepository) {
        return new MoveTeamUseCase(teamRepository);
    }

    @Bean
    public RemoveTeamMemberUseCase removeTeamMemberUseCase(TeamMemberRepository teamMemberRepository) {
        return new RemoveTeamMemberUseCase(teamMemberRepository);
    }

    @Bean
    public CreateTeamRoleUseCase createTeamRoleUseCase(
            TeamRoleRepository teamRoleRepository,
            TeamRepository teamRepository,
            PositiveIdGenerator idGenerator,
            Clock organizationClock) {
        return new CreateTeamRoleUseCase(teamRoleRepository, teamRepository, idGenerator, organizationClock);
    }

    @Bean
    public AssignTeamRoleUseCase assignTeamRoleUseCase(
            TeamMemberRoleRepository teamMemberRoleRepository,
            TeamMemberRepository teamMemberRepository,
            TeamRoleRepository teamRoleRepository,
            TeamRepository teamRepository,
            PositiveIdGenerator idGenerator,
            Clock organizationClock) {
        return new AssignTeamRoleUseCase(
                teamMemberRoleRepository, teamMemberRepository, teamRoleRepository, teamRepository,
                idGenerator, organizationClock);
    }

    @Bean
    public ListTeamsUseCase listTeamsUseCase(TeamRepository teamRepository) {
        return new ListTeamsUseCase(teamRepository);
    }

    @Bean
    public ListTeamRolesUseCase listTeamRolesUseCase(TeamRoleRepository teamRoleRepository) {
        return new ListTeamRolesUseCase(teamRoleRepository);
    }
}
