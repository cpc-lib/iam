package cc.ivera.iam.authorization.infrastructure.persistence.row;

/** Read-model row for tenant field policy list queries (DEF-178). */
public record FieldPolicyListRow(
        Long id,
        Long resourceId,
        String resourceCode,
        Long operationId,
        String operationCode,
        Long fieldId,
        String fieldCode,
        Boolean readable,
        Boolean writable,
        Boolean hidden,
        Long maskStrategyId,
        Integer priority,
        Long version) {
}
