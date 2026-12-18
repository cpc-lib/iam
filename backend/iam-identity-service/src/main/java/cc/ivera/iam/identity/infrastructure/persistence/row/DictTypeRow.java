package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;

public record DictTypeRow(
        long id,
        long tenantId,
        String dictType,
        String dictName,
        String status,
        String description,
        long version,
        Instant createdAt,
        Instant updatedAt) {
}
