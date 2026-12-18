package cc.ivera.iam.identity.application.port.out;

import cc.ivera.iam.identity.domain.model.UserRole;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface UserRoleRepository {

    UserRole save(UserRole userRole);

    Optional<UserRole> findActive(long tenantId, long userId, long roleId);

    default List<UserRole> findActiveByUser(long tenantId, long userId) {
        return List.of();
    }

    void revoke(long tenantId, long userId, long roleId);

    /**
     * DEF-173 ③: Revokes all active role bindings for an offboarded/disabled user.
     */
    default int revokeAllActiveByUser(long tenantId, long userId, Instant now) {
        return 0;
    }
}
