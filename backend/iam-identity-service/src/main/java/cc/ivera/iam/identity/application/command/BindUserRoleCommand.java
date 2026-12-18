package cc.ivera.iam.identity.application.command;

import java.time.Instant;

public record BindUserRoleCommand(
        long tenantId,
        long userId,
        long roleId,
        long version,
        String requestId,
        Long operatorId,
        Instant expireTime) {

    public BindUserRoleCommand(
            long tenantId,
            long userId,
            long roleId,
            long version,
            String requestId,
            Long operatorId) {
        this(tenantId, userId, roleId, version, requestId, operatorId, null);
    }

    public BindUserRoleCommand {
        if (tenantId <= 0 || userId <= 0 || roleId <= 0) {
            throw new IllegalArgumentException("ids must be positive");
        }
        if (version < 0) {
            throw new IllegalArgumentException("version must not be negative");
        }
    }
}
