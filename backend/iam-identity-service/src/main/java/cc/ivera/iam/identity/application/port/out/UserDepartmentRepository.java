package cc.ivera.iam.identity.application.port.out;

import cc.ivera.iam.identity.domain.model.UserDepartmentAssignment;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Persistence port for {@code iam_user_department} multi-department/position assignments (SPEC §2.2).
 */
public interface UserDepartmentRepository {

    List<UserDepartmentAssignment> listByUser(long tenantId, long userId, boolean includeHistory, Instant now);

    List<UserDepartmentAssignment> listActiveByUsers(long tenantId, List<Long> userIds, Instant now);

    Optional<UserDepartmentAssignment> findById(long tenantId, long userId, long assignmentId);

    void insert(UserDepartmentAssignment assignment, Instant now);

    boolean update(UserDepartmentAssignment assignment, long expectedVersion, Instant now);

    /**
     * Releases {@code primary_slot = NULL} on an active primary assignment either by demoting it
     * to {@code SECONDARY} ({@code revoke == false}) or revoking it ({@code revoke == true}).
     */
    boolean releasePrimarySlot(
            long tenantId,
            long userId,
            long assignmentId,
            boolean revoke,
            long expectedVersion,
            Instant now);

    boolean promoteToPrimary(
            long tenantId,
            long userId,
            long assignmentId,
            long expectedVersion,
            Instant now);

    boolean revoke(
            long tenantId,
            long userId,
            long assignmentId,
            long expectedVersion,
            Instant now);

    List<UserDepartmentAssignment> listActiveByDepartment(
            long tenantId,
            long departmentId,
            boolean includeSecondary,
            Instant now);

    int countActiveByDepartment(
            long tenantId,
            long departmentId,
            boolean includeSecondary,
            Instant now);

    int countActiveByPosition(long tenantId, long positionId, Instant now);

    /**
     * DEF-173 ③: Revokes all active department/position assignments when a user is offboarded/disabled.
     */
    default int revokeAllActiveByUser(long tenantId, long userId, Instant now) {
        return 0;
    }
}
