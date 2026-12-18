package cc.ivera.iam.authorization.application.service;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies SPEC 48 platform control-plane permission catalog isolation from ordinary TENANT_ADMIN roles.
 */
class BootstrapTenantPermissionsCatalogTest {

    @Test
    void platformGovernanceResourcesAreInBuiltinCatalogButNeverGrantedToOrdinaryTenantAdmins() {
        Map<String, List<String>> builtin = BootstrapTenantPermissionsUseCase.builtinCatalog();
        Map<String, List<String>> tenantAdmin = BootstrapTenantPermissionsUseCase.tenantAdminCatalog();

        assertThat(builtin).containsKeys("platform-tenant", "platform-package", "platform-menu-catalog");
        assertThat(builtin.get("platform-tenant")).contains("assign-menus", "read", "update");
        assertThat(builtin.get("platform-package")).contains("create", "read", "update");
        assertThat(builtin.get("platform-menu-catalog")).contains("create", "read", "update", "delete");

        // Ordinary TENANT_ADMIN must NEVER receive any platform control-plane resource permissions.
        assertThat(tenantAdmin).doesNotContainKeys(
                "platform-tenant", "platform-package", "platform-menu-catalog", "job");
        assertThat(tenantAdmin.get("tenant")).containsExactly("read");
    }
}
