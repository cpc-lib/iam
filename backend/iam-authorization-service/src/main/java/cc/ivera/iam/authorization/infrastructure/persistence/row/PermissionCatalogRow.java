package cc.ivera.iam.authorization.infrastructure.persistence.row;

/**
 * Read-model row for the tenant permission catalog (DEF-174): one row per active
 * permission definition joining resource and operation metadata.
 */
public record PermissionCatalogRow(
        Long permissionId,
        String resourceCode,
        String resourceName,
        String operationCode,
        String operationName) {
}
