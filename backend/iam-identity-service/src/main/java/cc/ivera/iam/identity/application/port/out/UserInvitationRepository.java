package cc.ivera.iam.identity.application.port.out;

import cc.ivera.iam.identity.domain.model.UserInvitation;

import java.time.Instant;
import java.util.Optional;

public interface UserInvitationRepository {

    void revokePendingByUser(long tenantId, long userId, Instant now);

    void insert(UserInvitation invitation);

    Optional<UserInvitation> findByTokenHash(long tenantId, String tokenHash);

    boolean markAccepted(long tenantId, long invitationId, long expectedVersion, Instant acceptedAt);
}
