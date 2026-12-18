package cc.ivera.iam.idempotency.row;

import java.time.Instant;

public record RecordRow(
        String requestHash,
        String status,
        Integer responseStatus,
        String responseContentType,
        byte[] responseBody,
        Instant expiresAt) {
}
