package cc.ivera.iam.sharing.infrastructure.persistence.row;

import java.time.Instant;

public record ShareAclOperationRow(
        long id,
        long tenantId,
        long shareId,
        long operationId,
        long version,
        Instant createdAt) {
}
