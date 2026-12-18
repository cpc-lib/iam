package cc.ivera.iam.identity.application.port.out;

import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserIdentity;
import cc.ivera.iam.identity.domain.model.UserStatus;

import java.util.List;
import java.util.Optional;

public interface UserRepository {

    User save(User user);

    Optional<User> findById(long tenantId, long userId);

    void updateStatus(long tenantId, long userId, UserStatus status, long expectedVersion);

    boolean updateUser(
            long tenantId,
            long userId,
            String displayName,
            String email,
            String phone,
            Long departmentId,
            Long positionId,
            long expectedVersion);

    default boolean syncPrimaryDepartmentMirror(
            long tenantId,
            long userId,
            Long departmentId,
            Long positionId,
            Long expectedVersion) {
        return true;
    }

    List<User> listUsers(
            Long tenantId,
            String keyword,
            Long departmentId,
            Long positionId,
            UserStatus status,
            int offset,
            int limit);

    default List<User> listUsersByCursor(
            Long tenantId,
            String keyword,
            Long departmentId,
            Long positionId,
            UserStatus status,
            Long cursorId,
            int limit) {
        return listUsers(tenantId, keyword, departmentId, positionId, status, 0, limit * 2).stream()
                .filter(u -> cursorId == null || u.id() < cursorId)
                .limit(limit)
                .toList();
    }

    long countUsers(
            Long tenantId,
            String keyword,
            Long departmentId,
            Long positionId,
            UserStatus status);

    List<User> listUsersByRoleId(Long tenantId, long roleId);

    default List<User> listActiveUsersByPositionId(long tenantId, long positionId) {
        return List.of();
    }

    default List<User> listActiveUsersByIds(long tenantId, List<Long> userIds) {
        return List.of();
    }

    boolean isTenantAdmin(long tenantId, long userId);

    default boolean hasRoleCode(long tenantId, long userId, String roleCode) {
        return false;
    }

    /**
     * Platform administrator check (DEF-167). Implementations MUST require the caller to
     * belong to the configured root tenant in addition to holding the {@code SUPER_ADMIN}
     * role; a role code alone never grants platform authority.
     */
    boolean isPlatformAdmin(long tenantId, long userId);

    default boolean isTenantAdministrator(long tenantId, long userId) {
        return isPlatformAdmin(tenantId, userId)
                || hasRoleCode(tenantId, userId, "TENANT_ADMIN");
    }

    void resetPassword(long tenantId, long userId, String passwordPhc);

    default void resetPassword(long tenantId, long userId, String passwordPhc, boolean requireReset) {
        resetPassword(tenantId, userId, passwordPhc);
    }

    void saveUserIdentity(
            long id,
            long tenantId,
            long userId,
            String identityType,
            String identityKey,
            Long credentialRef,
            String status);

    /** Active, non-deleted login identities for a user, ordered by identity id. */
    List<UserIdentity> findIdentitiesByUser(long tenantId, long userId);

    void initUserPassword(long tenantId, long userId, String rawPassword);

    Long findTenantIdByUserId(long userId);
}
