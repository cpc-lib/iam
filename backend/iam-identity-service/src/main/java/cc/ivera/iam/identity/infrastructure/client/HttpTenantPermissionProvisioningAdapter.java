package cc.ivera.iam.identity.infrastructure.client;

import cc.ivera.iam.common.web.client.InternalRestClientFactory;
import cc.ivera.iam.identity.application.port.out.TenantPermissionProvisioningPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * HTTP adapter invoking {@code iam-authorization-service} to initialize the tenant's
 * built-in PEP permission catalog and grant it to the initial {@code TENANT_ADMIN} role (DEF-061).
 */
public final class HttpTenantPermissionProvisioningAdapter implements TenantPermissionProvisioningPort {

    private static final Logger log = LoggerFactory.getLogger(HttpTenantPermissionProvisioningAdapter.class);

    private final RestClient restClient;

    public HttpTenantPermissionProvisioningAdapter(String authorizationBaseUrl) {
        this.restClient = InternalRestClientFactory.create(
                Objects.requireNonNull(authorizationBaseUrl, "authorizationBaseUrl must not be null"));
    }

    @Override
    public void provisionAdminPermissions(long tenantId, long adminRoleId) {
        try {
            restClient.post()
                    .uri("/internal/v1/authorization/tenants/{tenantId}/bootstrap-permissions", tenantId)
                    .header("X-Tenant-Id", String.valueOf(tenantId))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("adminRoleId", adminRoleId))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            log.error("Failed to provision admin permissions in iam-authorization-service: tenantId={}, adminRoleId={}",
                    tenantId, adminRoleId, ex);
            throw new IllegalStateException(
                    "Failed to provision initial tenant admin permissions for tenant " + tenantId, ex);
        }
    }

    @Override
    public void bumpTenantPermissionVersion(long tenantId, String reason) {
        try {
            restClient.post()
                    .uri("/internal/v1/authorization/tenants/{tenantId}/permission-version-bump", tenantId)
                    .header("X-Tenant-Id", String.valueOf(tenantId))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("reason", reason))
                    .retrieve()
                    .toBodilessEntity();
        } catch (Exception ex) {
            // DEF-174 Fail-Closed: without the version bump, cached ALLOW decisions would
            // keep authorizing deleted/disabled roles; surface the failure to the caller.
            log.error("Failed to bump tenant permission version in iam-authorization-service: tenantId={}, reason={}",
                    tenantId, reason, ex);
            throw new IllegalStateException(
                    "Failed to invalidate cached authorization decisions for tenant " + tenantId, ex);
        }
    }

    @Override
    public int pruneRevokedPermissions(long tenantId, List<String> revokedPermissionCodes, String reason) {
        if (revokedPermissionCodes == null || revokedPermissionCodes.isEmpty()) {
            return 0;
        }
        try {
            Map<String, Object> body = restClient.post()
                    .uri("/internal/v1/authorization/tenants/{tenantId}/sync-entitlement", tenantId)
                    .header("X-Tenant-Id", String.valueOf(tenantId))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(
                            "revokedPermissionCodes", revokedPermissionCodes,
                            "reason", reason == null ? "" : reason))
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {
                    });
            if (body != null && body.get("data") instanceof Map<?, ?> data) {
                Object count = data.get("prunedPermissionCount");
                if (count instanceof Number n) {
                    return n.intValue();
                }
            }
            return 0;
        } catch (Exception ex) {
            log.error("Failed to sync revoked API permissions in iam-authorization-service: tenantId={}, codes={}",
                    tenantId, revokedPermissionCodes, ex);
            throw new IllegalStateException(
                    "Failed to prune revoked backend API permissions for tenant " + tenantId, ex);
        }
    }
}
