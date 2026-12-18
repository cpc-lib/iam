package cc.ivera.iam.file.infrastructure.persistence;

import cc.ivera.iam.file.application.model.FileAggregate;
import cc.ivera.iam.file.application.port.out.FileRepository;
import cc.ivera.iam.file.infrastructure.persistence.mapper.FilePersistenceMapper;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class JdbcFileRepository implements FileRepository {

    private final FilePersistenceMapper mapper;

    public JdbcFileRepository(FilePersistenceMapper mapper) {
        this.mapper = Objects.requireNonNull(mapper);
    }

    @Override
    public FileAggregate save(FileAggregate file) {
        int updated = mapper.insertFile(file, Instant.now());
        if (updated != 1) {
            throw new IllegalStateException("file insert did not affect exactly one row");
        }
        return file;
    }

    @Override
    public Optional<FileAggregate> findById(long tenantId, long fileId) {
        return Optional.ofNullable(mapper.findFileById(tenantId, fileId));
    }

    @Override
    public Optional<Long> findReusableObjectIdForOwner(
            long tenantId, long ownerUserId, String sha256Hex, long fileSize) {
        return Optional.ofNullable(
                mapper.findReusableObjectIdForOwner(tenantId, ownerUserId, sha256Hex, fileSize));
    }

    @Override
    public List<FileAggregate> listByTenant(long tenantId, int limit) {
        List<FileAggregate> rows = mapper.findFilesByTenant(tenantId, limit);
        return rows == null ? List.of() : rows;
    }

    @Override
    public int deleteLogical(long tenantId, long fileId, long deleteMarker, long expectedVersion) {
        return mapper.deleteFileLogical(tenantId, fileId, deleteMarker, expectedVersion, Instant.now());
    }
}
