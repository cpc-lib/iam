package cc.ivera.iam.identity.application.model;

import cc.ivera.iam.identity.domain.model.RoleStatus;

public record CreateRoleResult(
        long roleId,
        RoleStatus status,
        long version) {
}
