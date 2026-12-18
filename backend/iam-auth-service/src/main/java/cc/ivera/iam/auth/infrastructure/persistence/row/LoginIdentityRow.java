package cc.ivera.iam.auth.infrastructure.persistence.row;

public record LoginIdentityRow(
        long tenantId, long userId, String userStatus) {
}
