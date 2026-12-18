package cc.ivera.iam.identity.infrastructure.persistence.row;

public record UiPageSchemaRow(
        String pageKey,
        String title,
        String resourceType,
        String operationsJson,
        String columnsJson) {
}
