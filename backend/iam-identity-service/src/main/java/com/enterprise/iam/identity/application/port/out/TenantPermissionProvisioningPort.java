package com.enterprise.iam.identity.application.port.out;

/**
 * Outbound port to provision default PEP resource/operation/permission entries
 * and grant them to the newly created tenant administrator role during bootstrap (DEF-061).
 */
public interface TenantPermissionProvisioningPort {

    void provisionAdminPermissions(long tenantId, long adminRoleId);
}
