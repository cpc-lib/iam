package cc.ivera.iam.identity.interfaces.http.dto;

import cc.ivera.iam.identity.domain.model.TenantStatus;

public record TenantBootstrapResponse(long tenantId, TenantStatus status, long operationId) {
}
