package cc.ivera.iam.authorization.infrastructure.persistence.row;

public record ActiveRolePermissionSnapshotRow(
        long roleId,
        long permissionId,
        String resourceCode,
        String operationCode) {
}
