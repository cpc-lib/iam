package cc.ivera.iam.file.infrastructure.persistence.row;

import java.time.Instant;

public record RetryCandidateRow(
        long fileId,
        long tenantId,
        String fileName,
        String declaredContentType,
        long fileSize,
        String sha256Hex,
        long version,
        int lastAttempt,
        Instant lastCompletedAt) {
}
