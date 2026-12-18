package cc.ivera.iam.auth.infrastructure.persistence.row;

public record LoginIdentityProjectionRow(
        long id,
        long tenantId,
        long userId,
        String tenantCode,
        String identityType,
        String identityKey,
        String userStatus,
        String tenantStatus,
        String identityStatus) {
}
