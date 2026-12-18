package cc.ivera.iam.identity.infrastructure.persistence.row;

import java.time.Instant;

public record GlobalPersonRow(
        long id,
        String primaryEmail,
        String primaryPhone,
        String fullName,
        String status,
        Instant createdAt,
        Instant updatedAt) {
}
