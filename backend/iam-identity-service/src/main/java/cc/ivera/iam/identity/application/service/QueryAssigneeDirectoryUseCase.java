package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.application.port.out.UserDepartmentRepository;
import cc.ivera.iam.identity.application.port.out.UserRepository;
import cc.ivera.iam.identity.domain.model.AssignmentStatus;
import cc.ivera.iam.identity.domain.model.AssignmentType;
import cc.ivera.iam.identity.domain.model.DepartmentMemberAssignment;
import cc.ivera.iam.identity.domain.model.User;
import cc.ivera.iam.identity.domain.model.UserDepartmentAssignment;
import cc.ivera.iam.identity.domain.model.UserStatus;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class QueryAssigneeDirectoryUseCase {

    private final UserRepository userRepository;
    private final UserDepartmentRepository userDepartmentRepository;
    private final Clock clock;

    public QueryAssigneeDirectoryUseCase(UserRepository userRepository) {
        this(userRepository, null, Clock.systemUTC());
    }

    public QueryAssigneeDirectoryUseCase(
            UserRepository userRepository,
            UserDepartmentRepository userDepartmentRepository,
            Clock clock) {
        this.userRepository = Objects.requireNonNull(userRepository, "userRepository must not be null");
        this.userDepartmentRepository = userDepartmentRepository;
        this.clock = clock == null ? Clock.systemUTC() : clock;
    }

    public List<User> resolveActiveUsers(
            long tenantId,
            List<Long> userIds,
            List<Long> roleIds,
            List<Long> positionIds) {
        if (tenantId <= 0) {
            throw new IllegalArgumentException("tenantId must be positive");
        }
        Map<Long, User> resolved = new LinkedHashMap<>();

        if (userIds != null && !userIds.isEmpty()) {
            for (User user : userRepository.listActiveUsersByIds(tenantId, userIds)) {
                if (user.status() == UserStatus.ACTIVE) {
                    resolved.putIfAbsent(user.id(), user);
                }
            }
        }
        if (roleIds != null) {
            for (Long roleId : roleIds) {
                if (roleId == null || roleId <= 0) {
                    continue;
                }
                for (User user : userRepository.listUsersByRoleId(tenantId, roleId)) {
                    if (user.status() == UserStatus.ACTIVE) {
                        resolved.putIfAbsent(user.id(), user);
                    }
                }
            }
        }
        if (positionIds != null) {
            for (Long positionId : positionIds) {
                if (positionId == null || positionId <= 0) {
                    continue;
                }
                for (User user : userRepository.listActiveUsersByPositionId(tenantId, positionId)) {
                    if (user.status() == UserStatus.ACTIVE) {
                        resolved.putIfAbsent(user.id(), user);
                    }
                }
            }
        }
        return List.copyOf(resolved.values());
    }

    public Optional<User> findUser(long tenantId, long userId) {
        return userRepository.findById(tenantId, userId);
    }

    public List<User> listDepartmentMembers(long tenantId, long departmentId) {
        return userRepository.listUsers(tenantId, null, departmentId, null, null, 0, 200);
    }

    public List<DepartmentMemberAssignment> listDepartmentMemberAssignments(
            long tenantId,
            long departmentId,
            boolean includeSecondary) {
        Instant now = clock.instant();
        List<User> deptUsers = userRepository.listUsers(tenantId, null, departmentId, null, null, 0, 200);
        if (userDepartmentRepository == null) {
            List<DepartmentMemberAssignment> fallback = new ArrayList<>(deptUsers.size());
            for (User user : deptUsers) {
                Instant eff = user.createdAt() == null ? now : user.createdAt();
                UserDepartmentAssignment synthetic = new UserDepartmentAssignment(
                        user.id(),
                        tenantId,
                        user.id(),
                        departmentId,
                        user.positionId(),
                        AssignmentType.PRIMARY,
                        true,
                        null,
                        0,
                        AssignmentStatus.ACTIVE,
                        eff,
                        null,
                        0L,
                        eff,
                        user.updatedAt());
                fallback.add(new DepartmentMemberAssignment(user, synthetic));
            }
            return fallback;
        }

        List<UserDepartmentAssignment> assignments = userDepartmentRepository.listActiveByDepartment(
                tenantId, departmentId, includeSecondary, now);
        if (assignments.isEmpty()) {
            return List.of();
        }
        Map<Long, User> usersById = new LinkedHashMap<>();
        for (User user : deptUsers) {
            usersById.put(user.id(), user);
        }
        List<DepartmentMemberAssignment> result = new ArrayList<>(assignments.size());
        for (UserDepartmentAssignment assignment : assignments) {
            User user = usersById.get(assignment.userId());
            if (user == null) {
                user = userRepository.findById(tenantId, assignment.userId()).orElse(null);
            }
            if (user != null) {
                result.add(new DepartmentMemberAssignment(user, assignment));
            }
        }
        return result;
    }

    public int countDepartmentMembers(long tenantId, long departmentId) {
        return countDepartmentMembers(tenantId, departmentId, true);
    }

    public int countDepartmentMembers(long tenantId, long departmentId, boolean includeSecondary) {
        if (userDepartmentRepository != null) {
            return userDepartmentRepository.countActiveByDepartment(
                    tenantId, departmentId, includeSecondary, clock.instant());
        }
        return (int) Math.min(Integer.MAX_VALUE, userRepository.countUsers(tenantId, null, departmentId, null, null));
    }

    public int countPositionAssignments(long tenantId, long positionId) {
        if (userDepartmentRepository != null) {
            return userDepartmentRepository.countActiveByPosition(tenantId, positionId, clock.instant());
        }
        return (int) Math.min(Integer.MAX_VALUE, userRepository.countUsers(tenantId, null, null, positionId, null));
    }
}
