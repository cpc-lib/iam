package com.enterprise.iam.workflow.application.port.out;

import java.util.List;
import java.util.Optional;

public interface IdentityDirectoryClientPort {

    List<DirectoryUser> resolveActiveUsers(long tenantId, List<Long> userIds, List<Long> roleIds, List<Long> positionIds);

    Optional<DirectoryUser> findUser(long tenantId, long userId);

    void deliverWorkflowCallback(
            long tenantId,
            long requestId,
            String idempotencyKey,
            String status,
            Long approverUserId,
            String comment);

    record DirectoryUser(
            long userId,
            String username,
            String displayName,
            Long departmentId,
            Long positionId,
            String status) {
    }
}
