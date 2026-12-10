package com.enterprise.iam.authorization.application.port.out;

import java.util.List;
import java.util.Map;

/**
 * Idempotently seeds built-in resource/operation/permission definitions and grants them
 * to a newly bootstrapped tenant administrator role (DEF-061).
 */
public interface TenantPermissionBootstrapRepository {

    int bootstrapAdminPermissions(
            long tenantId,
            long adminRoleId,
            Map<String, List<String>> resourceOperations);
}
