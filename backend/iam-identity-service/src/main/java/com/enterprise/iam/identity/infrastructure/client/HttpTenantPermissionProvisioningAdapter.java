package com.enterprise.iam.identity.infrastructure.client;

import com.enterprise.iam.common.web.client.InternalRestClientFactory;
import com.enterprise.iam.identity.application.port.out.TenantPermissionProvisioningPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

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
}
