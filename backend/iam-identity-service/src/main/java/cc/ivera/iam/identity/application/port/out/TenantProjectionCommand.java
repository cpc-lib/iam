package cc.ivera.iam.identity.application.port.out;

public record TenantProjectionCommand(
        long tenantId,
        String tenantCode,
        String tenantStatus) {
}
