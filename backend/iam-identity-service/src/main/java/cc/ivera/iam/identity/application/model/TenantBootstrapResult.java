package cc.ivera.iam.identity.application.model;

import cc.ivera.iam.identity.domain.model.TenantStatus;

public record TenantBootstrapResult(
        long tenantId,
        TenantStatus status,
        long operationId) {
}
