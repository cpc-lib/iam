package cc.ivera.iam.identity.application.port.out;

public record IdentityProjectionCommand(
        long identityId,
        long tenantId,
        long userId,
        String tenantCode,
        String identityType,
        String identityKey,
        String userStatus,
        String tenantStatus,
        String identityStatus,
        boolean deleted) {
}
