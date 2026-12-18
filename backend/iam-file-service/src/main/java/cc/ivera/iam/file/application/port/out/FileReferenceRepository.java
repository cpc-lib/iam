package cc.ivera.iam.file.application.port.out;

import cc.ivera.iam.file.application.model.FileReference;

import java.util.Optional;

public interface FileReferenceRepository {

    FileReference save(FileReference reference);

    Optional<FileReference> findById(long tenantId, long referenceId);
}
