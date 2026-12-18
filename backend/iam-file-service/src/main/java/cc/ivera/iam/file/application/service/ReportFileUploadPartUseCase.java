package cc.ivera.iam.file.application.service;

import cc.ivera.iam.file.application.command.ReportPartCommand;
import cc.ivera.iam.file.application.exception.ResourceNotFoundException;
import cc.ivera.iam.file.application.exception.UploadSessionAccessDeniedException;
import cc.ivera.iam.file.application.exception.VersionConflictException;
import cc.ivera.iam.file.application.port.out.FileUploadPartRepository;
import cc.ivera.iam.file.application.port.out.FileUploadSessionRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.file.domain.model.UploadPartStatus;
import cc.ivera.iam.file.domain.model.UploadSessionStatus;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;

public class ReportFileUploadPartUseCase {

    private final FileUploadPartRepository partRepository;
    private final FileUploadSessionRepository sessionRepository;
    private final PositiveIdGenerator idGenerator;
    private final Clock clock;

    public ReportFileUploadPartUseCase(
            FileUploadPartRepository partRepository,
            FileUploadSessionRepository sessionRepository,
            PositiveIdGenerator idGenerator,
            Clock clock) {
        this.partRepository = Objects.requireNonNull(partRepository);
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.clock = Objects.requireNonNull(clock);
    }

    @Transactional(rollbackFor = Exception.class)
    public void execute(ReportPartCommand command) {
        execute(command, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public void execute(ReportPartCommand command, Long callerUserId) {
        Objects.requireNonNull(command, "command must not be null");
        var session = sessionRepository.findById(command.tenantId(), command.uploadId())
                .orElseThrow(() -> new ResourceNotFoundException("upload session not found"));
        if (callerUserId != null && callerUserId != session.userId()) {
            throw new UploadSessionAccessDeniedException("upload session belongs to another user");
        }
        // OPT-FILE-01: reportPart is idempotent per (upload_session_id, part_number); decouple from
        // session.version so concurrent multi-part uploads do not fail with 409 version conflicts.
        UploadSessionStatus status = session.status();
        if (status != UploadSessionStatus.INIT
                && status != UploadSessionStatus.UPLOADING
                && status != UploadSessionStatus.VERIFYING) {
            throw new VersionConflictException("session is not part-acceptable in status " + status);
        }
        Instant now = clock.instant();
        if (session.expireAt() != null && !session.expireAt().isAfter(now)) {
            throw new VersionConflictException("upload session has expired");
        }
        if (command.partNumber() < 1 || command.partNumber() > session.partCount()) {
            throw new IllegalArgumentException("partNumber out of range for upload session");
        }
        if (command.partSize() > session.partSize()) {
            throw new IllegalArgumentException("partSize exceeds upload session partSize");
        }

        boolean alreadyReported = partRepository
                .findBySessionAndPartNumber(command.tenantId(), command.uploadId(), command.partNumber())
                .isPresent();
        long partId = idGenerator.nextId();
        partRepository.upsertUploaded(
                partId,
                command.tenantId(),
                command.uploadId(),
                command.partNumber(),
                command.partSize(),
                command.partSha256Hex(),
                command.storageEtag(),
                UploadPartStatus.UPLOADED,
                now);
        if (!alreadyReported) {
            sessionRepository.incrementUploadedPartCount(command.tenantId(), command.uploadId());
        }
    }
}
