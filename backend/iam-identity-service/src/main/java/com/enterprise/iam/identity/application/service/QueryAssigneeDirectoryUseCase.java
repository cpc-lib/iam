package com.enterprise.iam.identity.application.service;

import com.enterprise.iam.identity.application.port.out.UserRepository;
import com.enterprise.iam.identity.domain.model.User;
import com.enterprise.iam.identity.domain.model.UserStatus;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class QueryAssigneeDirectoryUseCase {

    private final UserRepository userRepository;

    public QueryAssigneeDirectoryUseCase(UserRepository userRepository) {
        this.userRepository = Objects.requireNonNull(userRepository, "userRepository must not be null");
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

    public int countDepartmentMembers(long tenantId, long departmentId) {
        return (int) Math.min(Integer.MAX_VALUE, userRepository.countUsers(tenantId, null, departmentId, null, null));
    }
}
