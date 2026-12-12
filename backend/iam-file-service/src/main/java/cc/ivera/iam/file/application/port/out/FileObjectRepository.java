package cc.ivera.iam.file.application.port.out;

import cc.ivera.iam.file.application.model.FileObject;

import java.util.Optional;

public interface FileObjectRepository {

    FileObject save(FileObject fileObject);

    /**
     * Persists a new object or reuses an existing ACTIVE deduplicated object with the same
     * {@code (sha256, fileSize)}, incrementing its reference count (DEF-119).
     */
    default FileObject saveOrReuse(FileObject fileObject) {
        return save(fileObject);
    }

    Optional<FileObject> findById(long objectId);

    void incrementReferenceCount(long objectId);

    void decrementReferenceCount(long objectId);
}
