package cc.ivera.iam.identity.infrastructure.persistence.row;

public record TenantEntitlementMetaRow(
        long tenantId,
        String tenantCode,
        String tenantName,
        String status,
        Long packageId,
        String entitlementMode,
        long entitlementVersion) {
}
