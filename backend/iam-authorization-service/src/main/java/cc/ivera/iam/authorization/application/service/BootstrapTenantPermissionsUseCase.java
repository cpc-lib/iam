package cc.ivera.iam.authorization.application.service;

import cc.ivera.iam.authorization.application.port.out.AuthorizationPlanCache;
import cc.ivera.iam.authorization.application.port.out.TenantPermissionBootstrapRepository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Seeds the canonical server-side PEP permission catalog and initializes tenant
 * permission version for a bootstrapped tenant admin role (DEF-061).
 */
public class BootstrapTenantPermissionsUseCase {

    /**
     * Platform control-plane resources whose write operations must never be granted to an
     * ordinary tenant's TENANT_ADMIN role (DEF-167): tenant lifecycle management belongs to
     * the platform control plane, and scheduled jobs are a platform-shared capability.
     */
    private static final Map<String, List<String>> PLATFORM_CONTROL_PLANE_OVERRIDES = Map.of(
            "tenant", List.of("read"),
            "job", List.of(),
            "platform-tenant", List.of(),
            "platform-package", List.of(),
            "platform-menu-catalog", List.of());

    private static final Map<String, List<String>> BUILTIN_CATALOG = buildCatalog();
    private static final Map<String, List<String>> TENANT_ADMIN_CATALOG = buildTenantAdminCatalog(BUILTIN_CATALOG);

    private final TenantPermissionBootstrapRepository bootstrapRepository;
    private final AuthorizationPlanCache planCache;

    public BootstrapTenantPermissionsUseCase(TenantPermissionBootstrapRepository bootstrapRepository) {
        this(bootstrapRepository, null);
    }

    public BootstrapTenantPermissionsUseCase(
            TenantPermissionBootstrapRepository bootstrapRepository,
            AuthorizationPlanCache planCache) {
        this.bootstrapRepository = Objects.requireNonNull(bootstrapRepository);
        this.planCache = planCache;
    }

    public int bootstrap(long tenantId, long adminRoleId) {
        if (tenantId <= 0 || adminRoleId <= 0) {
            throw new IllegalArgumentException("tenantId and adminRoleId must be positive");
        }
        int granted = bootstrapRepository.bootstrapAdminPermissions(
                tenantId, adminRoleId, BUILTIN_CATALOG, TENANT_ADMIN_CATALOG);
        if (planCache != null) {
            planCache.evictTenant(tenantId);
        }
        return granted;
    }

    public static Map<String, List<String>> builtinCatalog() {
        return BUILTIN_CATALOG;
    }

    static Map<String, List<String>> tenantAdminCatalog() {
        return TENANT_ADMIN_CATALOG;
    }

    private static Map<String, List<String>> buildTenantAdminCatalog(
            Map<String, List<String>> builtinCatalog) {
        Map<String, List<String>> catalog = new LinkedHashMap<>();
        builtinCatalog.forEach((resource, operations) -> {
            List<String> defaultOperations;
            if (PLATFORM_CONTROL_PLANE_OVERRIDES.containsKey(resource)) {
                defaultOperations = PLATFORM_CONTROL_PLANE_OVERRIDES.get(resource);
            } else {
                defaultOperations = operations.stream()
                        .filter(operation -> !operation.startsWith("platform-"))
                        .toList();
            }
            if (!defaultOperations.isEmpty()) {
                catalog.put(resource, defaultOperations);
            }
        });
        return Map.copyOf(catalog);
    }

    private static Map<String, List<String>> buildCatalog() {
        Map<String, List<String>> catalog = new LinkedHashMap<>();
        catalog.put("abac-policy", List.of("read", "create", "delete", "evaluate", "update-status"));
        catalog.put("api-key", List.of("read", "create", "revoke"));
        catalog.put("approval", List.of("read", "submit", "approve", "reject", "cancel"));
        catalog.put("audit", List.of("read", "verify", "retention-read", "retention-update"));
        catalog.put("audit-analytics", List.of("read", "archive-export"));
        catalog.put("authorization", List.of("explain"));
        catalog.put("data-scope", List.of("read", "create", "update", "delete"));
        catalog.put("department", List.of("read", "create", "update", "enable", "disable"));
        catalog.put("dict", List.of("read", "create", "update", "delete"));
        catalog.put("field-policy", List.of("read", "create", "update", "delete"));
        catalog.put("file", List.of("read", "create", "upload", "sign", "report-part", "complete", "abort", "download", "preview", "delete"));
        catalog.put("file-governance", List.of("read", "scan", "archive", "restore", "dr-drill"));
        catalog.put("idp", List.of("read", "manage"));
        catalog.put("job", List.of("read", "execute", "pause", "resume"));
        catalog.put("menu", List.of("read", "create", "update", "enable", "disable", "publish", "reorder", "delete"));
        catalog.put("mq-dead-letter", List.of(
                "read", "replay", "discard", "platform-read", "platform-replay", "platform-discard"));
        catalog.put("oidc-client", List.of("read", "manage"));
        catalog.put("organization", List.of("read", "create", "update", "enable", "disable", "delete"));
        catalog.put("outbox-event", List.of("read", "replay", "grant-budget", "discard"));
        catalog.put("platform-menu-catalog", List.of("read", "create", "update", "delete"));
        catalog.put("platform-package", List.of("read", "create", "update", "enable", "disable", "sync"));
        catalog.put("platform-tenant", List.of("read", "create", "update", "suspend", "enable", "disable", "assign-menus", "manage-admins"));
        catalog.put("position", List.of("read", "create", "update", "enable", "disable", "delete"));
        catalog.put("resource-field", List.of("read", "replace"));
        catalog.put("role", List.of("read", "create", "enable", "disable", "delete", "bind", "unbind", "update-menus"));
        catalog.put("role-permission", List.of("read", "replace"));
        catalog.put("role-permission-binding", List.of("replace-data-scopes", "replace-field-policies"));
        catalog.put("session", List.of("read", "revoke"));
        catalog.put("share", List.of("read", "create", "reshare", "revoke"));
        catalog.put("sod-policy", List.of("read", "create", "update", "evaluate"));
        catalog.put("team", List.of("read", "create", "move", "add-member", "remove-member", "create-role", "assign-role"));
        catalog.put("team-role-permission", List.of("read", "replace"));
        catalog.put("tenant", List.of("read", "create", "update", "enable", "disable"));
        catalog.put("user", List.of("read", "create", "update", "enable", "disable", "kick-sessions", "reset-password"));
        catalog.put("workflow-instance", List.of("read-all"));
        catalog.put("workflow-model", List.of("read", "create", "update", "publish", "disable", "validate", "create-route", "update-route", "delete-route", "preview-route"));
        catalog.put("workflow-task", List.of("read", "approve", "reject", "return", "transfer", "add-sign", "cancel", "resubmit"));
        return Map.copyOf(catalog);
    }
}
