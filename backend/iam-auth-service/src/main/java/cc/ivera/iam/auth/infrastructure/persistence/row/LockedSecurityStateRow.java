package cc.ivera.iam.auth.infrastructure.persistence.row;

public record LockedSecurityStateRow(
        long tokenVersion, long passwordVersion) {
}
