package cc.ivera.iam.organization.interfaces.rest;

import cc.ivera.iam.common.security.delegation.TrustedRequestContext;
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
import cc.ivera.iam.organization.domain.model.Team;
import cc.ivera.iam.organization.domain.model.TeamRole;
import cc.ivera.iam.organization.domain.model.TeamRoleStatus;
import cc.ivera.iam.organization.domain.model.TeamStatus;
import cc.ivera.iam.security.delegation.TrustedDelegationFilter;
import cc.ivera.iam.security.permission.RequirePermission;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.lang.reflect.Method;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Contract tests for GET /admin/v1/teams and GET /admin/v1/teams/{teamId}/roles (DEF-178 / DEF-181).
 */
class TeamListControllerTest {

    private TeamRepository teamRepository;
    private TeamRoleRepository teamRoleRepository;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        teamRepository = Mockito.mock(TeamRepository.class);
        teamRoleRepository = Mockito.mock(TeamRoleRepository.class);
        TeamController controller = new TeamController(
                Mockito.mock(CreateTeamUseCase.class),
                Mockito.mock(MoveTeamUseCase.class),
                Mockito.mock(AddTeamMemberUseCase.class),
                Mockito.mock(RemoveTeamMemberUseCase.class),
                Mockito.mock(CreateTeamRoleUseCase.class),
                Mockito.mock(AssignTeamRoleUseCase.class),
                new ListTeamsUseCase(teamRepository),
                new ListTeamRolesUseCase(teamRoleRepository));
        mockMvc = MockMvcBuilders
                .standaloneSetup(controller)
                .defaultRequest(get("/").accept(MediaType.APPLICATION_JSON))
                .build();
    }

    @Test
    void listEndpointsDeclareTeamReadPermission() throws Exception {
        Method listMethod = TeamController.class.getMethod("list", Long.class, HttpServletRequest.class);
        RequirePermission listPerm = listMethod.getAnnotation(RequirePermission.class);
        assertThat(listPerm).isNotNull();
        assertThat(listPerm.resource()).isEqualTo("team");
        assertThat(listPerm.operation()).isEqualTo("read");

        Method rolesMethod = TeamController.class.getMethod(
                "listRoles", Long.class, long.class, HttpServletRequest.class);
        RequirePermission rolesPerm = rolesMethod.getAnnotation(RequirePermission.class);
        assertThat(rolesPerm).isNotNull();
        assertThat(rolesPerm.resource()).isEqualTo("team");
        assertThat(rolesPerm.operation()).isEqualTo("read");
    }

    @Test
    void listsTeamsAndTeamRolesWithString64BitIds() throws Exception {
        long teamId = 9_007_199_254_740_995L;
        long orgId = 9_007_199_254_740_991L;
        long roleId = 9_007_199_254_740_998L;
        Instant now = Instant.parse("2026-12-16T00:00:00Z");

        when(teamRepository.listByTenant(1001L)).thenReturn(List.of(
                new Team(teamId, 1001L, orgId, null, "alpha-team", "Alpha Team",
                        "/" + teamId + "/", 0, TeamStatus.ACTIVE, 2L, now, now)));
        when(teamRoleRepository.listByTeam(1001L, teamId)).thenReturn(List.of(
                new TeamRole(roleId, 1001L, teamId, "TEAM_LEAD", "Team Lead", "Lead role",
                        TeamRoleStatus.ACTIVE, 1L, now, now)));

        TrustedRequestContext ctx = new TrustedRequestContext(
                1001L, 2001L, 3001L, "tok-team", "req-team", Instant.now().plusSeconds(30));

        mockMvc.perform(get("/admin/v1/teams")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].id").value(String.valueOf(teamId)))
                .andExpect(jsonPath("$.data[0].organizationId").value(String.valueOf(orgId)))
                .andExpect(jsonPath("$.data[0].teamCode").value("alpha-team"))
                .andExpect(jsonPath("$.data[0].version").value(2));

        mockMvc.perform(get("/admin/v1/teams/" + teamId + "/roles")
                        .requestAttr(TrustedDelegationFilter.TRUSTED_CONTEXT_ATTRIBUTE, ctx))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].id").value(String.valueOf(roleId)))
                .andExpect(jsonPath("$.data[0].teamId").value(String.valueOf(teamId)))
                .andExpect(jsonPath("$.data[0].roleCode").value("TEAM_LEAD"));
    }
}
