package cc.ivera.iam.authorization.application.port.out;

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
            Map<String, List<String>> resourceOperations,
            Map<String, List<String>> defaultGrantedOperations);

    /**
     * SPEC 48 Phase 2: revokes all active role permissions for the specified {@code resource:operation}
     * codes within the target tenant and bumps the tenant permission version.
     */
    default int pruneRevokedPermissionCodes(
            long tenantId,
            List<String> revokedPermissionCodes,
            String reason) {
        return 0;
    }

    /**
     * DEF-176 ①: Idempotently registers resource/operation/permission entries into the tenant's
     * permission catalog without granting them to any role automatically.
     */
    default int registerCatalogEntries(
            long tenantId,
            Map<String, List<String>> resourceOperations) {
        return 0;
    }
}
