package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;

public record DictDataRow(
        long id,
        long tenantId,
        String dictType,
        String dictLabel,
        String dictValue,
        int sortOrder,
        String status,
        String cssTag,
        boolean isDefault,
        String description,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
