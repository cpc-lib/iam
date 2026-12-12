package cc.ivera.iam.file.application.service;

import cc.ivera.iam.file.application.command.CreateFileReferenceCommand;
import cc.ivera.iam.file.application.exception.ResourceNotFoundException;
import cc.ivera.iam.file.application.exception.VersionConflictException;
import cc.ivera.iam.file.application.model.EntityResult;
import cc.ivera.iam.file.application.model.FileReferenceRow;
import cc.ivera.iam.file.application.port.out.FileObjectRepository;
import cc.ivera.iam.file.application.port.out.FileReferenceRepository;
import cc.ivera.iam.file.application.port.out.FileRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.file.domain.model.FileReferenceStatus;
import cc.ivera.iam.file.domain.model.FileState;
import org.springframework.transaction.annotation.Transactional;

import java.util.Objects;

public class CreateFileReferenceUseCase {

    private final FileReferenceRepository referenceRepository;
    private final FileRepository fileRepository;
    private final FileObjectRepository fileObjectRepository;
    private final PositiveIdGenerator idGenerator;

    public CreateFileReferenceUseCase(
            FileReferenceRepository referenceRepository,
            FileRepository fileRepository,
            FileObjectRepository fileObjectRepository,
            PositiveIdGenerator idGenerator) {
        this.referenceRepository = Objects.requireNonNull(referenceRepository);
        this.fileRepository = Objects.requireNonNull(fileRepository);
        this.fileObjectRepository = Objects.requireNonNull(fileObjectRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
    }

    @Transactional(rollbackFor = Exception.class)
    public EntityResult execute(CreateFileReferenceCommand command) {
        Objects.requireNonNull(command, "command must not be null");
        var file = fileRepository.findById(command.tenantId(), command.fileId())
                .orElseThrow(() -> new ResourceNotFoundException("file not found"));
        if (file.status() == FileState.DELETED
                || file.status() == FileState.PURGING
                || file.status() == FileState.PURGED
                || file.status() == FileState.QUARANTINED) {
            throw new VersionConflictException("cannot reference file in status " + file.status());
        }
        long referenceId = idGenerator.nextId();
        FileReferenceRow reference = new FileReferenceRow(
                referenceId,
                command.tenantId(),
                command.fileId(),
                command.resourceId(),
                command.resourceInstanceKey(),
                command.referenceType(),
                command.fieldId() == null ? 0L : command.fieldId(),
                command.sortOrder(),
                FileReferenceStatus.ACTIVE,
                1,
                0L);
        referenceRepository.save(reference);
        fileObjectRepository.incrementReferenceCount(file.objectId());
        return new EntityResult(referenceId, 0L, FileReferenceStatus.ACTIVE.name());
    }
}
