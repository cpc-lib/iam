package cc.ivera.iam.file.application.service;

import cc.ivera.iam.file.application.command.DeleteFileCommand;
import cc.ivera.iam.file.application.exception.FileLockedException;
import cc.ivera.iam.file.application.exception.ResourceNotFoundException;
import cc.ivera.iam.file.application.exception.VersionConflictException;
import cc.ivera.iam.file.application.model.FileResult;
import cc.ivera.iam.file.application.port.out.FileObjectRepository;
import cc.ivera.iam.file.application.port.out.FileRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.file.application.port.out.TenantQuotaEnforcementPort;
import cc.ivera.iam.file.domain.model.FileState;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

public class DeleteLogicalFileUseCase {

    private final FileRepository fileRepository;
    private final FileObjectRepository fileObjectRepository;
    private final PositiveIdGenerator idGenerator;
    private final TenantQuotaEnforcementPort quotaPort;

    public DeleteLogicalFileUseCase(
            FileRepository fileRepository,
            FileObjectRepository fileObjectRepository,
            PositiveIdGenerator idGenerator) {
        this(fileRepository, fileObjectRepository, idGenerator, null);
    }

    public DeleteLogicalFileUseCase(
            FileRepository fileRepository,
            FileObjectRepository fileObjectRepository,
            PositiveIdGenerator idGenerator,
            TenantQuotaEnforcementPort quotaPort) {
        this.fileRepository = Objects.requireNonNull(fileRepository);
        this.fileObjectRepository = Objects.requireNonNull(fileObjectRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.quotaPort = quotaPort;
    }

    @Transactional(rollbackFor = Exception.class)
    public FileResult execute(DeleteFileCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        var file = fileRepository.findById(command.tenantId(), command.fileId())
                .orElseThrow(() -> new ResourceNotFoundException("file not found"));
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
        long deleteMarker = idGenerator.nextId();
        int updated = fileRepository.deleteLogical(
                command.tenantId(),
                command.fileId(),
                deleteMarker,
                command.version());
        if (updated == 0) {
            throw new VersionConflictException("file version mismatch during delete");
        }
        fileObjectRepository.decrementReferenceCount(file.objectId());
        if (quotaPort != null) {
            quotaPort.releaseUsed(command.tenantId(), file.fileSize());
        }
        return new FileResult(
                command.fileId(),
                FileState.DELETED,
                file.scanStatus(),
                command.version() + 1);
    }
}
