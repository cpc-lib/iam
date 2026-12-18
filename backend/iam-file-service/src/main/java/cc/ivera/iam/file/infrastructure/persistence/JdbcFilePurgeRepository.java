package cc.ivera.iam.file.infrastructure.persistence;

import cc.ivera.iam.file.application.model.OrphanObject;
import cc.ivera.iam.file.application.model.PurgeCandidate;
import cc.ivera.iam.file.application.port.out.FilePurgeRepository;
import cc.ivera.iam.file.infrastructure.persistence.mapper.FilePersistenceMapper;
import cc.ivera.iam.file.infrastructure.persistence.row.OrphanObjectRow;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

public class JdbcFilePurgeRepository implements FilePurgeRepository {

    private final FilePersistenceMapper mapper;
    private final TransactionTemplate transaction;

    public JdbcFilePurgeRepository(FilePersistenceMapper mapper) {
        this(mapper, null);
    }

    public JdbcFilePurgeRepository(FilePersistenceMapper mapper, TransactionTemplate transaction) {
        this.mapper = Objects.requireNonNull(mapper);
        this.transaction = transaction;
    }

    @Override
    public List<PurgeCandidate> findPurgeCandidates(Instant retentionDue, Instant createdBeforeCutoff, int limit) {
        return mapper.findPurgeCandidates(retentionDue, createdBeforeCutoff, limit);
    }

    @Override
    public int countActiveReferences(long tenantId, long fileId) {
        return mapper.countActiveReferences(tenantId, fileId);
    }

    @Override
    public int countOtherNonPurgedFilesForObject(long objectId, long excludingFileId) {
        return mapper.countOtherNonPurgedFilesForObject(objectId, excludingFileId);
    }

    @Override
    public int countNonPurgedFilesForObject(long objectId) {
        return mapper.countNonPurgedFilesForObject(objectId);
    }

    @Override
    public List<OrphanObject> findOrphanObjects(Instant createdBefore, int limit) {
        List<OrphanObjectRow> rows = mapper.selectOrphanObjects(createdBefore, limit);
        return rows.stream()
                .map(row -> new OrphanObject(row.id(), row.bucketName(), row.objectKey(), row.status()))
                .collect(Collectors.toList());
    }

    @Override
    public List<PurgeCandidate> findStalePurgingFiles(Instant staleBefore, int limit) {
        return mapper.selectStalePurgingFiles(staleBefore, limit);
    }

    @Override
    public int markFilePurging(long tenantId, long fileId, long expectedVersion) {
        return mapper.markFilePurging(tenantId, fileId, expectedVersion, Instant.now());
    }

    @Override
    public int markObjectPurging(long objectId) {
        return mapper.markObjectPurging(objectId, Instant.now());
    }

    @Override
    public void revertObjectPurging(long objectId) {
        mapper.revertObjectPurging(objectId, Instant.now());
    }

    @Override
    public void markObjectPurged(long objectId) {
        // ds0-only transition (global iam_file_object); used by the orphan reclaimer where
        // there is no tenant file row to advance.
        mapper.markObjectPurged(objectId, Instant.now());
    }

    @Override
    public void markPurged(long tenantId, long fileId, long objectId) {
        Instant now = Instant.now();
        // dsN (tenant iam_file) and ds0 (global iam_file_object) must never share a local
        // transaction (§10.9.8 red line 2): two independent single-shard transactions.
        runInTransaction(() -> {
            int files = mapper.markFilePurged(tenantId, fileId, now);
            if (files != 1) {
                throw new IllegalStateException("file PURGED transition did not affect exactly one row");
            }
        });
        runInTransaction(() -> mapper.markObjectPurged(objectId, now));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markFileOnlyPurged(long tenantId, long fileId) {
        Instant now = Instant.now();
        int files = mapper.markFilePurged(tenantId, fileId, now);
        if (files != 1) {
            throw new IllegalStateException("file PURGED transition did not affect exactly one row");
        }
    }

    @Override
    public void markFilePurgedOnly(long tenantId, long fileId) {
        // Idempotent variant for stale-purge recovery: 0 rows means a previous attempt already
        // applied PURGED, which must not abort the recovery pass (DEF-154).
        mapper.markFilePurged(tenantId, fileId, Instant.now());
    }

    @Override
    public void revertPurging(long tenantId, long fileId, long objectId) {
        Instant now = Instant.now();
        // dsN then ds0 in two independent single-shard transactions (§10.9.8 red line 2).
        runInTransaction(() -> mapper.revertFilePurging(tenantId, fileId, now));
        runInTransaction(() -> mapper.revertObjectPurging(objectId, now));
    }

    private void runInTransaction(Runnable action) {
        if (transaction == null) {
            action.run();
            return;
        }
        transaction.executeWithoutResult(status -> action.run());
    }
}
