package cc.ivera.iam.organization.application.port.out;

import cc.ivera.iam.organization.domain.model.TeamMember;

import java.util.Optional;

public interface TeamMemberRepository {

    TeamMember save(TeamMember teamMember);

    Optional<TeamMember> findActive(long tenantId, long teamId, long userId);

    void removeMember(long tenantId, long teamId, long userId, long expectedVersion);
}
