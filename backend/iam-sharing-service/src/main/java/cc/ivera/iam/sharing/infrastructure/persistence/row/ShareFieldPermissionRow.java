package cc.ivera.iam.sharing.infrastructure.persistence.row;

public record ShareFieldPermissionRow(
        long fieldId,
        boolean readable,
        boolean writable,
        boolean hidden,
        Long maskStrategyId) {
}
