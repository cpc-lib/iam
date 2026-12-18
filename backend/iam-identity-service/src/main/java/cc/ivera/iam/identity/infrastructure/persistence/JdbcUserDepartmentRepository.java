package cc.ivera.iam.identity.infrastructure.persistence;

import cc.ivera.iam.identity.application.port.out.UserDepartmentRepository;
import cc.ivera.iam.identity.domain.model.AssignmentStatus;
import cc.ivera.iam.identity.domain.model.AssignmentType;
import cc.ivera.iam.identity.domain.model.UserAssignmentException;
import cc.ivera.iam.identity.domain.model.UserDepartmentAssignment;
import cc.ivera.iam.identity.infrastructure.persistence.mapper.IdentityPersistenceMapper;
import cc.ivera.iam.identity.infrastructure.persistence.row.UserDepartmentRow;
import org.springframework.dao.DuplicateKeyException;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public class JdbcUserDepartmentRepository implements UserDepartmentRepository {

    private final IdentityPersistenceMapper mapper;

    public JdbcUserDepartmentRepository(IdentityPersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
    }

    @Override
    public List<UserDepartmentAssignment> listByUser(long tenantId, long userId, boolean includeHistory, Instant now) {
        return mapper.selectUserDepartmentsByUser(tenantId, userId, includeHistory, now).stream()
                .map(JdbcUserDepartmentRepository::toDomain)
                .toList();
    }

    @Override
    public List<UserDepartmentAssignment> listActiveByUsers(long tenantId, List<Long> userIds, Instant now) {
        if (userIds == null || userIds.isEmpty()) {
            return List.of();
        }
        return mapper.selectActiveUserDepartmentsByUsers(tenantId, userIds, now).stream()
                .map(JdbcUserDepartmentRepository::toDomain)
                .toList();
    }

    @Override
    public Optional<UserDepartmentAssignment> findById(long tenantId, long userId, long assignmentId) {
        return Optional.ofNullable(mapper.selectUserDepartmentById(tenantId, userId, assignmentId))
                .map(JdbcUserDepartmentRepository::toDomain);
    }

    @Override
    public void insert(UserDepartmentAssignment assignment, Instant now) {
        boolean active = assignment.status() == AssignmentStatus.ACTIVE;
        Integer primarySlot = (active && assignment.primary()) ? 1 : null;
        Integer activeSlot = active ? 1 : null;
        try {
            int updated = mapper.insertUserDepartment(
                    assignment.id(),
                    assignment.tenantId(),
                    assignment.userId(),
                    assignment.departmentId(),
                    assignment.positionId(),
                    assignment.assignmentType().name(),
                    assignment.primary() ? 1 : 0,
                    primarySlot,
                    activeSlot,
                    assignment.reportingManagerId(),
                    assignment.sortOrder(),
                    assignment.status().name(),
                    assignment.effectiveFrom(),
                    assignment.effectiveTo(),
                    assignment.version(),
                    now);
            if (updated != 1) {
                throw new IllegalStateException("user department insert did not affect exactly one row");
            }
        } catch (DuplicateKeyException ex) {
            throw UserAssignmentException.conflict(
                    UserAssignmentException.CODE_ASSIGNMENT_CONFLICT,
                    "duplicate active assignment or primary department conflict");
        }
    }

    @Override
    public boolean update(UserDepartmentAssignment assignment, long expectedVersion, Instant now) {
        Integer primarySlot = (assignment.status() == AssignmentStatus.ACTIVE && assignment.primary()) ? 1 : null;
        try {
            int updated = mapper.updateUserDepartment(
                    assignment.tenantId(),
                    assignment.userId(),
                    assignment.id(),
                    assignment.departmentId(),
                    assignment.positionId(),
                    assignment.assignmentType().name(),
                    assignment.primary() ? 1 : 0,
                    primarySlot,
                    assignment.reportingManagerId(),
                    assignment.sortOrder(),
                    assignment.effectiveFrom(),
                    assignment.effectiveTo(),
                    expectedVersion,
                    now);
            return updated == 1;
        } catch (DuplicateKeyException ex) {
            throw UserAssignmentException.conflict(
                    UserAssignmentException.CODE_ASSIGNMENT_CONFLICT,
                    "duplicate active assignment or primary department conflict");
        }
    }

    @Override
    public boolean releasePrimarySlot(
            long tenantId,
            long userId,
            long assignmentId,
            boolean revoke,
            long expectedVersion,
            Instant now) {
        return mapper.releasePrimaryUserDepartmentSlot(
                tenantId, userId, assignmentId, revoke, expectedVersion, now) == 1;
    }

    @Override
    public boolean promoteToPrimary(
            long tenantId,
            long userId,
            long assignmentId,
            long expectedVersion,
            Instant now) {
        try {
            return mapper.promoteUserDepartmentToPrimary(
                    tenantId, userId, assignmentId, expectedVersion, now) == 1;
        } catch (DuplicateKeyException ex) {
            throw UserAssignmentException.conflict(
                    UserAssignmentException.CODE_PRIMARY_CONFLICT,
                    "concurrent primary assignment conflict");
        }
    }

    @Override
    public boolean revoke(
            long tenantId,
            long userId,
            long assignmentId,
            long expectedVersion,
            Instant now) {
        return mapper.revokeUserDepartment(tenantId, userId, assignmentId, expectedVersion, now) == 1;
    }

    @Override
    public List<UserDepartmentAssignment> listActiveByDepartment(
            long tenantId,
            long departmentId,
            boolean includeSecondary,
            Instant now) {
        return mapper.selectActiveUserDepartmentsByDepartment(tenantId, departmentId, includeSecondary, now).stream()
                .map(JdbcUserDepartmentRepository::toDomain)
                .toList();
    }

    @Override
    public int countActiveByDepartment(
            long tenantId,
            long departmentId,
            boolean includeSecondary,
            Instant now) {
        return mapper.countActiveUserDepartmentsByDepartment(tenantId, departmentId, includeSecondary, now);
    }

    @Override
    public int countActiveByPosition(long tenantId, long positionId, Instant now) {
        return mapper.countActiveUserDepartmentsByPosition(tenantId, positionId, now);
    }

    @Override
    public int revokeAllActiveByUser(long tenantId, long userId, Instant now) {
        return mapper.revokeAllActiveUserDepartmentsByUser(tenantId, userId, now == null ? Instant.now() : now);
    }

    private static UserDepartmentAssignment toDomain(UserDepartmentRow row) {
        return new UserDepartmentAssignment(
                row.id(),
                row.tenantId(),
                row.userId(),
                row.departmentId(),
                row.positionId(),
                AssignmentType.valueOf(row.assignmentType()),
                row.primary(),
                row.reportingManagerId(),
                row.sortOrder(),
                AssignmentStatus.valueOf(row.status()),
                row.effectiveFrom(),
                row.effectiveTo(),
                row.version(),
                row.createdAt(),
                row.updatedAt());
    }
}
