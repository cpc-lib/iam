package cc.ivera.iam.organization.application.service;

import cc.ivera.iam.organization.application.command.AssignTeamRoleCommand;
import cc.ivera.iam.organization.application.model.AssignTeamRoleResult;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.organization.application.port.out.TeamMemberRepository;
import cc.ivera.iam.organization.application.port.out.TeamMemberRoleRepository;
import cc.ivera.iam.organization.application.port.out.TeamRepository;
import cc.ivera.iam.organization.application.port.out.TeamRoleRepository;
import cc.ivera.iam.organization.domain.model.TeamMemberRole;
import cc.ivera.iam.organization.domain.model.TeamMemberRoleStatus;
import cc.ivera.iam.organization.domain.model.TeamMemberStatus;
import cc.ivera.iam.organization.domain.model.TeamRoleStatus;
import cc.ivera.iam.organization.domain.model.TeamStatus;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

public final class AssignTeamRoleUseCase {

    private final TeamMemberRoleRepository teamMemberRoleRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final TeamRoleRepository teamRoleRepository;
    private final TeamRepository teamRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;

    public AssignTeamRoleUseCase(
            TeamMemberRoleRepository teamMemberRoleRepository,
            TeamMemberRepository teamMemberRepository,
            TeamRoleRepository teamRoleRepository,
            TeamRepository teamRepository,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this.teamMemberRoleRepository = Objects.requireNonNull(teamMemberRoleRepository);
        this.teamMemberRepository = Objects.requireNonNull(teamMemberRepository);
        this.teamRoleRepository = Objects.requireNonNull(teamRoleRepository);
        this.teamRepository = Objects.requireNonNull(teamRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
    }

    public AssignTeamRoleResult assign(AssignTeamRoleCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        var team = teamRepository.findById(command.tenantId(), command.teamId())
                .orElseThrow(() -> new IllegalArgumentException("team not found"));
        if (team.status() != TeamStatus.ACTIVE) {
            throw new IllegalStateException("team is not active");
        }

        var member = teamMemberRepository.findActive(
                command.tenantId(), command.teamId(), command.userId())
                .orElseThrow(() -> new IllegalArgumentException("team member not found"));
        if (member.membershipStatus() != TeamMemberStatus.ACTIVE) {
            throw new IllegalStateException("team member is not active");
        }

        var role = teamRoleRepository.findById(command.tenantId(), command.teamRoleId())
                .orElseThrow(() -> new IllegalArgumentException("team role not found"));
        if (role.teamId() != command.teamId()) {
            throw new IllegalArgumentException("team role does not belong to target team");
        }
        if (role.status() != TeamRoleStatus.ACTIVE) {
            throw new IllegalStateException("team role is not active");
        }

        var existing = teamMemberRoleRepository.findActive(
                command.tenantId(), command.teamId(), command.userId(), command.teamRoleId());
        if (existing.isPresent()) {
            return new AssignTeamRoleResult(
                    existing.get().id(), existing.get().status(), existing.get().version());
        }

        Instant now = clock.instant();
        long teamMemberRoleId = idGenerator.nextId();
        TeamMemberRole assignment = new TeamMemberRole(
                teamMemberRoleId,
                command.tenantId(),
                command.teamId(),
                command.userId(),
                command.teamRoleId(),
                TeamMemberRoleStatus.ACTIVE,
                now,
                null,
                0);
        teamMemberRoleRepository.save(assignment);
        return new AssignTeamRoleResult(teamMemberRoleId, TeamMemberRoleStatus.ACTIVE, 0);
    }

    /**
     * Grants a team role upon approval workflow completion (invoked internally by iam-identity-service, DEF-004).
     */
    public AssignTeamRoleResult assignByApproval(long tenantId, long userId, long teamRoleId, int durationHours) {
        var role = teamRoleRepository.findById(tenantId, teamRoleId)
                .orElseThrow(() -> new IllegalArgumentException("team role not found: " + teamRoleId));
        if (role.status() != TeamRoleStatus.ACTIVE) {
            throw new IllegalStateException("team role is not active");
        }
        long teamId = role.teamId();
        var existing = teamMemberRoleRepository.findActive(tenantId, teamId, userId, teamRoleId);
        if (existing.isPresent()) {
            return new AssignTeamRoleResult(
                    existing.get().id(), existing.get().status(), existing.get().version());
        }
        Instant now = clock.instant();
        Instant expireTime = now.plus(java.time.Duration.ofHours(durationHours <= 0 ? 168 : durationHours));
        long teamMemberRoleId = idGenerator.nextId();
        TeamMemberRole assignment = new TeamMemberRole(
                teamMemberRoleId,
                tenantId,
                teamId,
                userId,
                teamRoleId,
                TeamMemberRoleStatus.ACTIVE,
                now,
                expireTime,
                0);
        teamMemberRoleRepository.save(assignment);
        return new AssignTeamRoleResult(teamMemberRoleId, TeamMemberRoleStatus.ACTIVE, 0);
    }
}
