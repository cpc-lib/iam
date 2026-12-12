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

    private static final Map<String, List<String>> BUILTIN_CATALOG = buildCatalog();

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
        int granted = bootstrapRepository.bootstrapAdminPermissions(tenantId, adminRoleId, BUILTIN_CATALOG);
        if (planCache != null) {
            planCache.evictTenant(tenantId);
        }
        return granted;
    }

    public static Map<String, List<String>> builtinCatalog() {
        return BUILTIN_CATALOG;
    }

    private static Map<String, List<String>> buildCatalog() {
        Map<String, List<String>> catalog = new LinkedHashMap<>();
        catalog.put("abac-policy", List.of("read", "create", "delete", "evaluate", "update-status"));
        catalog.put("approval", List.of("read", "submit", "approve", "reject", "cancel"));
        catalog.put("audit", List.of("read"));
        catalog.put("audit-analytics", List.of("read", "archive-export"));
        catalog.put("authorization", List.of("explain"));
        catalog.put("data-scope", List.of("read", "create"));
        catalog.put("department", List.of("read", "create", "update", "enable", "disable"));
        catalog.put("dict", List.of("read", "create", "update", "delete"));
        catalog.put("field-policy", List.of("read", "create"));
        catalog.put("file", List.of("read", "create", "upload", "sign", "report-part", "complete", "abort", "download", "preview", "delete"));
        catalog.put("file-governance", List.of("read", "scan", "archive", "restore", "dr-drill"));
        catalog.put("job", List.of("read", "execute", "pause", "resume"));
        catalog.put("menu", List.of("read", "create", "update", "enable", "disable", "publish", "reorder", "delete"));
        catalog.put("mq-dead-letter", List.of("read", "replay", "discard"));
        catalog.put("organization", List.of("read", "create", "update", "enable", "disable", "delete"));
        catalog.put("outbox-event", List.of("read", "replay", "grant-budget", "discard"));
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
        catalog.put("tenant", List.of("read", "update", "enable", "disable"));
        catalog.put("user", List.of("read", "create", "update", "enable", "disable", "kick-sessions", "reset-password"));
        catalog.put("workflow-instance", List.of("read-all"));
        catalog.put("workflow-model", List.of("read", "create", "update", "publish", "disable", "validate", "create-route", "update-route", "delete-route", "preview-route"));
        catalog.put("workflow-task", List.of("read", "approve", "reject", "return", "transfer", "add-sign", "cancel", "resubmit"));
        return Map.copyOf(catalog);
    }
}
