package cc.ivera.iam.file.application.service;

import cc.ivera.iam.file.application.command.CompleteUploadCommand;
import cc.ivera.iam.file.application.exception.ResourceNotFoundException;
import cc.ivera.iam.file.application.exception.UploadSessionAccessDeniedException;
import cc.ivera.iam.file.application.exception.VersionConflictException;
import cc.ivera.iam.file.application.model.FileAggregate;
import cc.ivera.iam.file.application.model.FileObject;
import cc.ivera.iam.file.application.model.FileResult;
import cc.ivera.iam.file.application.port.out.FileObjectRepository;
import cc.ivera.iam.file.application.port.out.FileObjectStoragePort;
import cc.ivera.iam.file.application.port.out.FileRepository;
import cc.ivera.iam.file.application.port.out.FileUploadSessionRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.file.application.port.out.TenantQuotaEnforcementPort;
import cc.ivera.iam.file.domain.model.FileObjectStatus;
import cc.ivera.iam.file.domain.model.FileScanStatus;
import cc.ivera.iam.file.domain.model.FileState;
import cc.ivera.iam.file.domain.model.UploadSessionStatus;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Objects;

public class CompleteFileUploadUseCase {

    private final FileUploadSessionRepository sessionRepository;
    private final FileObjectRepository fileObjectRepository;
    private final FileRepository fileRepository;
    private final PositiveIdGenerator idGenerator;
    private final FileObjectStoragePort storagePort;
    private final TenantQuotaEnforcementPort quotaPort;
    private final Clock clock;

    public CompleteFileUploadUseCase(
            FileUploadSessionRepository sessionRepository,
            FileObjectRepository fileObjectRepository,
            FileRepository fileRepository,
            PositiveIdGenerator idGenerator) {
        this(sessionRepository, fileObjectRepository, fileRepository, idGenerator, null, null, null);
    }

    public CompleteFileUploadUseCase(
            FileUploadSessionRepository sessionRepository,
            FileObjectRepository fileObjectRepository,
            FileRepository fileRepository,
            PositiveIdGenerator idGenerator,
            FileObjectStoragePort storagePort) {
        this(sessionRepository, fileObjectRepository, fileRepository, idGenerator, storagePort, null, null);
    }

    public CompleteFileUploadUseCase(
            FileUploadSessionRepository sessionRepository,
            FileObjectRepository fileObjectRepository,
            FileRepository fileRepository,
            PositiveIdGenerator idGenerator,
            FileObjectStoragePort storagePort,
            TenantQuotaEnforcementPort quotaPort,
            Clock clock) {
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.fileObjectRepository = Objects.requireNonNull(fileObjectRepository);
        this.fileRepository = Objects.requireNonNull(fileRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.storagePort = storagePort;
        this.quotaPort = quotaPort;
        this.clock = clock;
    }

    @Transactional(rollbackFor = Exception.class)
    public FileResult execute(CompleteUploadCommand command) {
        return execute(command, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public FileResult execute(CompleteUploadCommand command, Long callerUserId) {
        Objects.requireNonNull(command, "command must not be null");
        var session = sessionRepository.findById(command.tenantId(), command.uploadId())
                .orElseThrow(() -> new ResourceNotFoundException("upload session not found"));
        if (callerUserId != null && callerUserId != session.userId()) {
            throw new UploadSessionAccessDeniedException("upload session belongs to another user");
        }
        if (session.version() != command.version()) {
            throw new VersionConflictException("session version mismatch");
        }
        if (session.status() == UploadSessionStatus.COMPLETED
                || session.status() == UploadSessionStatus.ABORTED
                || session.status() == UploadSessionStatus.EXPIRED
                || session.status() == UploadSessionStatus.FAILED) {
            throw new VersionConflictException("session is already terminal in status " + session.status());
        }
        if (clock != null && session.expireAt() != null && !session.expireAt().isAfter(clock.instant())) {
            throw new VersionConflictException("upload session has expired");
        }
        if (command.wholeSha256Hex() != null
                && !command.wholeSha256Hex().isBlank()
                && session.wholeSha256Hex() != null
                && !command.wholeSha256Hex().equalsIgnoreCase(session.wholeSha256Hex())) {
            throw new IllegalArgumentException("wholeSha256 mismatch with upload session");
        }

        if (storagePort != null
                && storagePort.supportsRemoteMultipart()
                && session.storageUploadId() != null
                && !session.storageUploadId().isBlank()
                && !session.storageUploadId().startsWith("upload-")) {
            var uploadedParts = command.parts().stream()
                    .map(p -> new FileObjectStoragePort.UploadedPart(p.partNumber(), p.storageEtag()))
                    .toList();
            storagePort.completeMultipartUpload(
                    session.bucketName(),
                    session.objectKey(),
                    session.storageUploadId(),
                    uploadedParts);
        }

        long objectId = idGenerator.nextId();
        FileObject fileObject = new FileObject(
                objectId,
                session.wholeSha256Hex(),
                session.fileSize(),
                session.bucketName(),
                session.objectKey(),
                null,
                "STANDARD",
                FileObjectStatus.ACTIVE,
                1L);
        FileObject storedObject = fileObjectRepository.saveOrReuse(fileObject);
        long resolvedObjectId = storedObject != null ? storedObject.id() : objectId;

        long fileId = idGenerator.nextId();
        FileAggregate file = new FileAggregate(
                fileId,
                session.tenantId(),
                resolvedObjectId,
                session.fileName(),
                session.declaredContentType(),
                session.fileSize(),
                session.wholeSha256Hex(),
                session.userId(),
                FileState.VERIFYING,
                FileScanStatus.PENDING,
                false,
                0L,
                0L);
        fileRepository.save(file);

        sessionRepository.markStatus(
                command.tenantId(),
                command.uploadId(),
                UploadSessionStatus.COMPLETED,
                fileId,
                command.version());
        if (quotaPort != null) {
            quotaPort.commitReserved(session.tenantId(), session.quotaReservationBytes());
        }

        return new FileResult(fileId, FileState.VERIFYING, FileScanStatus.PENDING, 0L);
    }
}
