package cc.ivera.iam.auth.infrastructure.persistence.row;

public record LockedCredentialRow(
        String passwordPhc,
        long passwordVersion,
        String status) {
}
