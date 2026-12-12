package cc.ivera.iam.organization.application.service;

import cc.ivera.iam.organization.application.command.MoveTeamCommand;
import cc.ivera.iam.organization.application.model.MoveTeamResult;
import cc.ivera.iam.organization.application.port.out.TeamRepository;
import cc.ivera.iam.organization.domain.model.Team;
import cc.ivera.iam.organization.domain.model.TeamStatus;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

public class MoveTeamUseCase {

    static final int MAX_ANCESTOR_WALK = 32;

    private final TeamRepository teamRepository;

    public MoveTeamUseCase(TeamRepository teamRepository) {
        this.teamRepository = Objects.requireNonNull(teamRepository);
    }

    @Transactional(rollbackFor = Exception.class)
    public MoveTeamResult move(MoveTeamCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        Team team = teamRepository.findById(command.tenantId(), command.teamId())
                .orElseThrow(() -> new IllegalArgumentException("team not found"));
        if (team.status() != TeamStatus.ACTIVE) {
            throw new IllegalStateException("team is not active");
        }

        Long newParentTeamId = command.newParentTeamId();
        String newPath;
        int newDepth;
        if (newParentTeamId == null) {
            newPath = "/" + team.id() + "/";
            newDepth = 0;
        } else {
            if (newParentTeamId == command.teamId()) {
                throw new IllegalStateException("move would create a cycle");
            }
            Team newParent = teamRepository.findById(command.tenantId(), newParentTeamId)
                    .orElseThrow(() -> new IllegalArgumentException("parent team not found"));
            if (newParent.status() != TeamStatus.ACTIVE) {
                throw new IllegalStateException("parent team is not active");
            }
            if (newParent.organizationId() != team.organizationId()) {
                throw new IllegalStateException("cannot move team across organizations");
            }
            long cursor = newParentTeamId;
            boolean reachedRoot = false;
            for (int i = 0; i < MAX_ANCESTOR_WALK; i++) {
                if (cursor == command.teamId()) {
                    throw new IllegalStateException("move would create a cycle");
                }
                Team ancestor = teamRepository.findById(command.tenantId(), cursor)
                        .orElseThrow(() -> new IllegalArgumentException("parent team not found"));
                Long next = ancestor.parentTeamId();
                if (next == null) {
                    reachedRoot = true;
                    break;
                }
                cursor = next;
            }
            if (!reachedRoot) {
                throw new IllegalStateException("team hierarchy depth exceeds maximum allowed");
            }
            newDepth = newParent.depth() + 1;
            if (newDepth > MAX_ANCESTOR_WALK) {
                throw new IllegalStateException("team hierarchy depth exceeds maximum allowed");
            }
            newPath = newParent.materializedPath() + team.id() + "/";
        }

        teamRepository.moveTeamWithPath(
                command.tenantId(),
                command.teamId(),
                newParentTeamId,
                team.materializedPath(),
                newPath,
                newDepth,
                newDepth - team.depth(),
                command.version());

        Team reloaded = teamRepository.findById(command.tenantId(), command.teamId())
                .orElseThrow(() -> new IllegalStateException("team not found after move"));
        return new MoveTeamResult(reloaded.id(), reloaded.status(), reloaded.version());
    }
}
