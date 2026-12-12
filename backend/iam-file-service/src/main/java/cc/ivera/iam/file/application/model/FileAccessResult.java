package cc.ivera.iam.file.application.model;

import cc.ivera.iam.file.domain.model.FileAccessMode;

import java.time.Instant;

public record FileAccessResult(
        FileAccessMode mode,
        String accessUrl,
        Instant expiresAt,
        long auditId) {
}
