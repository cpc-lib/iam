package cc.ivera.iam.file.application.service;

import cc.ivera.iam.file.application.command.SignPartCommand;
import cc.ivera.iam.file.application.exception.ResourceNotFoundException;
import cc.ivera.iam.file.application.exception.UploadSessionAccessDeniedException;
import cc.ivera.iam.file.application.exception.VersionConflictException;
import cc.ivera.iam.file.application.model.SignPartResult;
import cc.ivera.iam.file.application.port.out.FileUploadSessionRepository;
import cc.ivera.iam.file.application.port.out.ObjectUrlSignerPort;
import cc.ivera.iam.file.domain.model.FileAccessMode;
import cc.ivera.iam.file.domain.model.UploadSessionStatus;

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
        // OPT-FILE-01: signPart is a side-effect-free URL signing operation; decouple from session.version
        // so browsers can sign and upload multiple parts concurrently without 409 version lock contention.
        UploadSessionStatus status = session.status();
        if (status != UploadSessionStatus.INIT && status != UploadSessionStatus.UPLOADING) {
            throw new VersionConflictException("session is not signable in status " + status);
        }
        Instant now = clock.instant();
        if (session.expireAt() != null && !session.expireAt().isAfter(now)) {
            throw new VersionConflictException("upload session has expired");
        }
        if (command.partNumber() < 1 || command.partNumber() > session.partCount()) {
            throw new IllegalArgumentException("partNumber out of range for upload session");
        }
        if (command.expectedSize() > session.partSize()) {
            throw new IllegalArgumentException("expectedSize exceeds upload session partSize");
        }

        Instant expiresAt = now.plus(SIGN_TTL);
        String uploadUrl = urlSigner.signPartUploadUrl(
                session.bucketName(),
                session.objectKey(),
                session.storageUploadId(),
                command.uploadId(),
                command.partNumber(),
                command.expectedSize(),
                SIGN_TTL);
        Map<String, String> requiredHeaders = new LinkedHashMap<>();
        // OPT-FILE-03: do not emit browser Forbidden Header "Content-Length" in requiredHeaders.
        requiredHeaders.put("Content-Type", "application/octet-stream");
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
