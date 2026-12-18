package cc.ivera.iam.identity.infrastructure.persistence;

import cc.ivera.iam.identity.application.port.out.UserInvitationRepository;
import cc.ivera.iam.identity.domain.model.UserInvitation;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.PlatformGovernanceMapper;
import cc.ivera.iam.identity.infrastructure.persistence.row.UserInvitationRow;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

public final class JdbcUserInvitationRepository implements UserInvitationRepository {

    private final PlatformGovernanceMapper mapper;

    public JdbcUserInvitationRepository(PlatformGovernanceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public void revokePendingByUser(long tenantId, long userId, Instant now) {
        mapper.revokePendingInvitationsByUser(tenantId, userId, now);
    }

    @Override
    public void insert(UserInvitation invitation) {
        int inserted = mapper.insertUserInvitation(
                invitation.id(),
                invitation.tenantId(),
                invitation.userId(),
                invitation.tokenHash(),
                invitation.status(),
                invitation.expiresAt(),
                invitation.createdBy(),
                invitation.createdAt());
        if (inserted != 1) {
            throw new IllegalStateException("user invitation insert did not affect one row");
        }
    }

    @Override
    public Optional<UserInvitation> findByTokenHash(long tenantId, String tokenHash) {
        return Optional.ofNullable(mapper.selectUserInvitationByTokenHash(tenantId, tokenHash))
                .map(JdbcUserInvitationRepository::toDomain);
    }

    @Override
    public boolean markAccepted(long tenantId, long invitationId, long expectedVersion, Instant acceptedAt) {
        return mapper.markUserInvitationAccepted(tenantId, invitationId, expectedVersion, acceptedAt) == 1;
    }

    private static UserInvitation toDomain(UserInvitationRow r) {
        return new UserInvitation(
                r.id(),
                r.tenantId(),
                r.userId(),
                r.tokenHash(),
                r.status(),
                r.expiresAt(),
                r.acceptedAt(),
                r.createdBy(),
                r.version(),
                r.createdAt(),
                r.updatedAt());
    }
}
