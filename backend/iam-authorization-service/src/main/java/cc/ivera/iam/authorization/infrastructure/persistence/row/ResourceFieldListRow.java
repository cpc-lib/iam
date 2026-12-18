package cc.ivera.iam.authorization.infrastructure.persistence.row;

/** Read-model row for resource field list queries (DEF-178). */
public record ResourceFieldListRow(
        Long id,
        Long resourceId,
        String fieldCode,
        String propertyPath,
        String columnName,
        String dataType,
        String sensitiveLevel,
        Boolean systemManaged,
        String status,
        Long version) {
}
