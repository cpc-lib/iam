package cc.ivera.iam.file.interfaces.rest.dto;

import cc.ivera.iam.file.domain.model.FileAccessMode;

import java.time.Instant;

public record FileAccessResponse(
        FileAccessMode mode,
        String accessUrl,
        Instant expiresAt,
        long auditId) {
}
