package cc.ivera.iam.file.application.port.out;

import cc.ivera.iam.file.application.model.FileObject;

import java.util.Optional;

public interface FileObjectRepository {

    FileObject save(FileObject fileObject);

    /**
     * Looks up a global deduplication candidate. Callers MUST prove ownership of the actual
     * uploaded content before incrementing its reference count (DEF-150).
     */
    default Optional<FileObject> findActiveBySha256AndSize(String sha256Hex, long fileSize) {
        return Optional.empty();
    }

    Optional<FileObject> findById(long objectId);

    void incrementReferenceCount(long objectId);

    void decrementReferenceCount(long objectId);
}
