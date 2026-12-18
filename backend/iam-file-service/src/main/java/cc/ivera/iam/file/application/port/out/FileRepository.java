package cc.ivera.iam.file.application.port.out;

import cc.ivera.iam.file.application.model.FileAggregate;

import java.util.List;
import java.util.Optional;

public interface FileRepository {

    FileAggregate save(FileAggregate file);

    Optional<FileAggregate> findById(long tenantId, long fileId);

    /**
     * Returns an object already owned by this exact uploader and therefore eligible for
     * instant upload. Empty is the Fail-Closed default: unproven hashes require real upload.
     */
    default Optional<Long> findReusableObjectIdForOwner(
            long tenantId, long ownerUserId, String sha256Hex, long fileSize) {
        return Optional.empty();
    }

    default List<FileAggregate> listByTenant(long tenantId, int limit) {
        return List.of();
    }

    int deleteLogical(long tenantId, long fileId, long deleteMarker, long expectedVersion);
}
