package cc.ivera.iam.file.application.service;

import cc.ivera.iam.audit.client.AuditEvent;
import cc.ivera.iam.audit.client.AuditEventRecorder;
import cc.ivera.iam.file.application.command.DeleteFileCommand;
import cc.ivera.iam.file.application.exception.FileLockedException;
import cc.ivera.iam.file.application.exception.ResourceNotFoundException;
import cc.ivera.iam.file.application.exception.UploadSessionAccessDeniedException;
import cc.ivera.iam.file.application.exception.VersionConflictException;
import cc.ivera.iam.file.application.model.FileResult;
import cc.ivera.iam.file.application.port.out.FileObjectRepository;
import cc.ivera.iam.file.application.port.out.FileRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.file.application.port.out.TenantQuotaEnforcementPort;
import cc.ivera.iam.file.domain.model.FileState;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Objects;
import java.util.function.Supplier;

public class DeleteLogicalFileUseCase {

    private final FileRepository fileRepository;
    private final FileObjectRepository fileObjectRepository;
    private final PositiveIdGenerator idGenerator;
    private final TenantQuotaEnforcementPort quotaPort;
    private final TransactionTemplate transaction;
    private final AuditEventRecorder auditEventRecorder;

    public DeleteLogicalFileUseCase(
            FileRepository fileRepository,
            FileObjectRepository fileObjectRepository,
            PositiveIdGenerator idGenerator) {
        this(fileRepository, fileObjectRepository, idGenerator, null, null);
    }

    public DeleteLogicalFileUseCase(
            FileRepository fileRepository,
            FileObjectRepository fileObjectRepository,
            PositiveIdGenerator idGenerator,
            TenantQuotaEnforcementPort quotaPort) {
        this(fileRepository, fileObjectRepository, idGenerator, quotaPort, null);
    }

    public DeleteLogicalFileUseCase(
            FileRepository fileRepository,
            FileObjectRepository fileObjectRepository,
            PositiveIdGenerator idGenerator,
            TenantQuotaEnforcementPort quotaPort,
            TransactionTemplate transaction) {
        this(fileRepository, fileObjectRepository, idGenerator, quotaPort, transaction, null);
    }

    public DeleteLogicalFileUseCase(
            FileRepository fileRepository,
            FileObjectRepository fileObjectRepository,
            PositiveIdGenerator idGenerator,
            TenantQuotaEnforcementPort quotaPort,
            TransactionTemplate transaction,
            AuditEventRecorder auditEventRecorder) {
        this.fileRepository = Objects.requireNonNull(fileRepository);
        this.fileObjectRepository = Objects.requireNonNull(fileObjectRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.quotaPort = quotaPort;
        this.transaction = transaction;
        this.auditEventRecorder = auditEventRecorder;
    }

    public FileResult execute(DeleteFileCommand command) {
        return execute(command, null);
    }

    public FileResult execute(DeleteFileCommand command, Long callerUserId) {
        Objects.requireNonNull(command, "command must not be null");
        var file = fileRepository.findById(command.tenantId(), command.fileId())
                .orElseThrow(() -> new ResourceNotFoundException("file not found"));
        // OPT-FILE-04: Object-level owner check (Fail-Closed horizontal IDOR prevention).
        if (callerUserId != null && callerUserId > 0
                && file.ownerUserId() > 0 && callerUserId != file.ownerUserId()) {
            throw new UploadSessionAccessDeniedException("file belongs to another user");
        }
        if (file.status() == FileState.DELETED
                || file.status() == FileState.PURGING
                || file.status() == FileState.PURGED) {
            throw new VersionConflictException("file is already deleted or purged: " + file.status());
        }
        if (file.legalHold()) {
            throw new FileLockedException("file is under legal hold");
        }
        if (file.version() != command.version()) {
            throw new VersionConflictException("file version mismatch");
        }
        // ds0 (global iam_file_object) first, then dsN (tenant iam_file / quota): two
        // non-overlapping single-shard transactions (§10.9.8 red line 2). reference_count is
        // observational; the purge reconciler recounts live references before physical delete.
        inTransactionWithoutResult(() -> fileObjectRepository.decrementReferenceCount(file.objectId()));
        return inTransaction(() -> {
            long deleteMarker = idGenerator.nextId();
            int updated = fileRepository.deleteLogical(
                    command.tenantId(),
                    command.fileId(),
                    deleteMarker,
                    command.version());
            if (updated == 0) {
                throw new VersionConflictException("file version mismatch during delete");
            }
            if (quotaPort != null) {
                quotaPort.releaseUsed(command.tenantId(), file.fileSize());
            }
            if (auditEventRecorder != null) {
                long effectiveActorId = (callerUserId != null && callerUserId > 0)
                        ? callerUserId
                        : (file.ownerUserId() > 0 ? file.ownerUserId() : 1L);
                auditEventRecorder.record(new AuditEvent(
                        command.tenantId(),
                        effectiveActorId,
                        "FILE_DELETE",
                        "FILE",
                        command.fileId(),
                        java.util.Map.of("reason", command.reason(), "fileName", file.fileName()),
                        command.traceId(),
                        java.time.Instant.now()));
            }
            return new FileResult(
                    command.fileId(),
                    FileState.DELETED,
                    file.scanStatus(),
                    command.version() + 1);
        });
    }

    private <T> T inTransaction(Supplier<T> action) {
        if (transaction == null) {
            return action.get();
        }
        return transaction.execute(status -> action.get());
    }

    private void inTransactionWithoutResult(Runnable action) {
        if (transaction == null) {
            action.run();
            return;
        }
        transaction.executeWithoutResult(status -> action.run());
    }
}
