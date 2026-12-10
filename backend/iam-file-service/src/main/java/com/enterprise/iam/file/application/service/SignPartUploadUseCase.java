package com.enterprise.iam.file.application.service;

import com.enterprise.iam.file.application.command.SignPartCommand;
import com.enterprise.iam.file.application.exception.ResourceNotFoundException;
import com.enterprise.iam.file.application.exception.UploadSessionAccessDeniedException;
import com.enterprise.iam.file.application.exception.VersionConflictException;
import com.enterprise.iam.file.application.model.SignPartResult;
import com.enterprise.iam.file.application.port.out.FileUploadSessionRepository;
import com.enterprise.iam.file.application.port.out.ObjectUrlSignerPort;
import com.enterprise.iam.file.domain.model.FileAccessMode;
import com.enterprise.iam.file.domain.model.UploadSessionStatus;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

public final class SignPartUploadUseCase {

    static final Duration SIGN_TTL = Duration.ofMinutes(15);
    static final String STORAGE_BASE = "https://storage.local/upload";

    private final FileUploadSessionRepository sessionRepository;
    private final Clock clock;
    private final ObjectUrlSignerPort urlSigner;

    public SignPartUploadUseCase(FileUploadSessionRepository sessionRepository, Clock clock) {
        this(sessionRepository, clock, STORAGE_BASE);
    }

    public SignPartUploadUseCase(
            FileUploadSessionRepository sessionRepository,
            Clock clock,
            String uploadBaseUrl) {
        this(sessionRepository, clock, staticFallbackSigner(uploadBaseUrl));
    }

    public SignPartUploadUseCase(
            FileUploadSessionRepository sessionRepository,
            Clock clock,
            ObjectUrlSignerPort urlSigner) {
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.clock = Objects.requireNonNull(clock);
        this.urlSigner = Objects.requireNonNull(urlSigner, "urlSigner must not be null");
    }

    public SignPartResult execute(SignPartCommand command) {
        return execute(command, null);
    }

    public SignPartResult execute(SignPartCommand command, Long callerUserId) {
        Objects.requireNonNull(command, "command must not be null");
        var session = sessionRepository.findById(command.tenantId(), command.uploadId())
                .orElseThrow(() -> new ResourceNotFoundException("upload session not found"));
        if (callerUserId != null && callerUserId != session.userId()) {
            throw new UploadSessionAccessDeniedException("upload session belongs to another user");
        }
        if (session.version() != command.version()) {
            throw new VersionConflictException("session version mismatch");
        }
        UploadSessionStatus status = session.status();
        if (status != UploadSessionStatus.INIT && status != UploadSessionStatus.UPLOADING) {
            throw new VersionConflictException("session is not signable in status " + status);
        }

        Instant expiresAt = clock.instant().plus(SIGN_TTL);
        String uploadUrl = urlSigner.signPartUploadUrl(
                session.bucketName(),
                session.objectKey(),
                session.storageUploadId(),
                command.uploadId(),
                command.partNumber(),
                SIGN_TTL);
        Map<String, String> requiredHeaders = new LinkedHashMap<>();
        requiredHeaders.put("Content-Type", "application/octet-stream");
        requiredHeaders.put("Content-Length", String.valueOf(command.expectedSize()));
        return new SignPartResult(uploadUrl, expiresAt, requiredHeaders);
    }

    private static ObjectUrlSignerPort staticFallbackSigner(String uploadBaseUrl) {
        String normalizedBase = (uploadBaseUrl == null || uploadBaseUrl.isBlank())
                ? STORAGE_BASE
                : uploadBaseUrl.trim().replaceAll("/+$", "");
        return new ObjectUrlSignerPort() {
            @Override
            public String signPartUploadUrl(
                    String bucketName, String objectKey, long uploadId, int partNumber, Duration ttl) {
                return normalizedBase + "/" + uploadId + "/" + partNumber
                        + "?token=" + Long.toUnsignedString(uploadId) + "-" + partNumber;
            }

            @Override
            public String signObjectDownloadUrl(
                    String bucketName, String objectKey, long fileId, long auditId, FileAccessMode mode, Duration ttl) {
                throw new UnsupportedOperationException("download signing not configured");
            }
        };
    }
}
