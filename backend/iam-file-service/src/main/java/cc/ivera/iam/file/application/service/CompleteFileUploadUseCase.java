package cc.ivera.iam.file.application.service;

import cc.ivera.iam.file.application.command.CompleteUploadCommand;
import cc.ivera.iam.file.application.exception.FileContentProofException;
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
import cc.ivera.iam.file.application.model.UploadSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.util.Objects;
import java.util.function.Supplier;

public class CompleteFileUploadUseCase {

    private static final Logger log = LoggerFactory.getLogger(CompleteFileUploadUseCase.class);

    private final FileUploadSessionRepository sessionRepository;
    private final FileObjectRepository fileObjectRepository;
    private final FileRepository fileRepository;
    private final PositiveIdGenerator idGenerator;
    private final FileObjectStoragePort storagePort;
    private final TenantQuotaEnforcementPort quotaPort;
    private final Clock clock;
    private final TransactionTemplate transaction;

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
        this(sessionRepository, fileObjectRepository, fileRepository, idGenerator,
                storagePort, quotaPort, clock, null);
    }

    public CompleteFileUploadUseCase(
            FileUploadSessionRepository sessionRepository,
            FileObjectRepository fileObjectRepository,
            FileRepository fileRepository,
            PositiveIdGenerator idGenerator,
            FileObjectStoragePort storagePort,
            TenantQuotaEnforcementPort quotaPort,
            Clock clock,
            TransactionTemplate transaction) {
        this.sessionRepository = Objects.requireNonNull(sessionRepository);
        this.fileObjectRepository = Objects.requireNonNull(fileObjectRepository);
        this.fileRepository = Objects.requireNonNull(fileRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.storagePort = storagePort;
        this.quotaPort = quotaPort;
        this.clock = clock;
        this.transaction = transaction;
    }

    public FileResult execute(CompleteUploadCommand command) {
        return execute(command, null);
    }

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

        // DEF-150: verify EVERY real upload before any deduplication decision. Besides proving
        // ownership, this makes proof failure independent of global hash existence and prevents
        // attackers from poisoning CAS with a new object carrying a forged hash.
        if (storagePort == null) {
            throw new FileContentProofException("content ownership proof requires object storage access");
        }
        storagePort.verifyContentHash(
                session.bucketName(),
                session.objectKey(),
                session.wholeSha256Hex(),
                session.fileSize());

        // Only a proven upload may reuse an existing object. If none exists, insert only; a
        // concurrent unique-key conflict fails closed instead of falling back to unproven reuse.
        var existingObject = fileObjectRepository.findActiveBySha256AndSize(
                session.wholeSha256Hex(), session.fileSize());
        FileObject storedObject;
        if (existingObject.isPresent()) {
            FileObject existing = existingObject.get();
            storedObject = inTransaction(() -> {
                fileObjectRepository.incrementReferenceCount(existing.id());
                return existing;
            });
            discardDuplicateUpload(session, existing);
        } else {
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
            storedObject = inTransaction(() -> fileObjectRepository.save(fileObject));
        }
        long resolvedObjectId = storedObject.id();

        long fileId = idGenerator.nextId();
        // dsN (tenant-sharded tables): single-shard local transaction.
        return inTransaction(() -> {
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
        });
    }

    private <T> T inTransaction(Supplier<T> action) {
        if (transaction == null) {
            return action.get();
        }
        return transaction.execute(status -> action.get());
    }

    /**
     * DEF-156: after a proven upload is deduplicated onto an existing object, the bytes just
     * uploaded under this session's own key are unreachable — no {@code iam_file_object} row
     * will ever point at them. Delete them idempotently so repeated content does not
     * accumulate invisible storage. A failed delete never fails the user request; it is
     * logged (with bucket/key) for the object-storage lifecycle rule to reap.
     */
    private void discardDuplicateUpload(UploadSession session, FileObject existing) {
        if (storagePort == null) {
            return;
        }
        boolean sameObject = session.bucketName().equals(existing.bucketName())
                && session.objectKey().equals(existing.objectKey());
        if (sameObject) {
            return;
        }
        try {
            storagePort.delete(session.bucketName(), session.objectKey());
        } catch (RuntimeException ex) {
            log.error("failed to discard deduplicated upload bucket={} key={}; "
                            + "left to the storage lifecycle rule",
                    session.bucketName(), session.objectKey(), ex);
        }
    }
}
