package com.enterprise.iam.organization.domain.model;

import java.util.Objects;

public record OrganizationLeaderChainItem(
        int level,
        long departmentId,
        String orgCode,
        String orgName,
        Long leaderUserId) {

    public OrganizationLeaderChainItem {
        if (level <= 0) {
            throw new IllegalArgumentException("level must be positive");
        }
        if (departmentId <= 0) {
            throw new IllegalArgumentException("departmentId must be positive");
        }
        Objects.requireNonNull(orgCode, "orgCode must not be null");
        Objects.requireNonNull(orgName, "orgName must not be null");
    }
}
