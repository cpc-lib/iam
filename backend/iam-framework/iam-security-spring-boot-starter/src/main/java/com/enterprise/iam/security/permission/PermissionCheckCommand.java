package com.enterprise.iam.security.permission;

import java.util.Map;

public record PermissionCheckCommand(
        long tenantId,
        long subjectId,
        long sessionId,
        String resourceCode,
        String operationCode,
        String resourceInstanceId,
        String requestId,
        Map<String, Object> context) {
}
