package cc.ivera.iam.file.application.service;

import cc.ivera.iam.file.application.command.CreateFileReferenceCommand;
import cc.ivera.iam.file.application.exception.ResourceNotFoundException;
import cc.ivera.iam.file.application.exception.VersionConflictException;
import cc.ivera.iam.file.application.model.EntityResult;
import cc.ivera.iam.file.application.model.FileReference;
import cc.ivera.iam.file.application.port.out.FileObjectRepository;
import cc.ivera.iam.file.application.port.out.FileReferenceRepository;
import cc.ivera.iam.file.application.port.out.FileRepository;
import cc.ivera.iam.common.core.id.PositiveIdGenerator;
import cc.ivera.iam.file.domain.model.FileReferenceStatus;
import cc.ivera.iam.file.domain.model.FileState;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Objects;

public class CreateFileReferenceUseCase {

    private final FileReferenceRepository referenceRepository;
    private final FileRepository fileRepository;
    private final FileObjectRepository fileObjectRepository;
    private final PositiveIdGenerator idGenerator;
    private final TransactionTemplate transaction;

    public CreateFileReferenceUseCase(
            FileReferenceRepository referenceRepository,
            FileRepository fileRepository,
            FileObjectRepository fileObjectRepository,
            PositiveIdGenerator idGenerator) {
        this(referenceRepository, fileRepository, fileObjectRepository, idGenerator, null);
    }

    public CreateFileReferenceUseCase(
            FileReferenceRepository referenceRepository,
            FileRepository fileRepository,
            FileObjectRepository fileObjectRepository,
            PositiveIdGenerator idGenerator,
            TransactionTemplate transaction) {
        this.referenceRepository = Objects.requireNonNull(referenceRepository);
        this.fileRepository = Objects.requireNonNull(fileRepository);
        this.fileObjectRepository = Objects.requireNonNull(fileObjectRepository);
        this.idGenerator = Objects.requireNonNull(idGenerator);
        this.transaction = transaction;
    }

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
        FileReference reference = new FileReference(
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
        // ds0 (global iam_file_object) first, then dsN (tenant iam_file_reference): two
        // non-overlapping single-shard transactions (§10.9.8 red line 2). reference_count is
        // observational; the purge reconciler recounts live references before physical delete,
        // so any transient drift between the two phases is harmless.
        inTransactionWithoutResult(() -> fileObjectRepository.incrementReferenceCount(file.objectId()));
        inTransactionWithoutResult(() -> referenceRepository.save(reference));
        return new EntityResult(referenceId, 0L, FileReferenceStatus.ACTIVE.name());
    }

    private void inTransactionWithoutResult(Runnable action) {
        if (transaction == null) {
            action.run();
            return;
        }
        transaction.executeWithoutResult(status -> action.run());
    }
}
