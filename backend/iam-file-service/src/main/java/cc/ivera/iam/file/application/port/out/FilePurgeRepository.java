package cc.ivera.iam.file.application.port.out;

import cc.ivera.iam.file.application.model.OrphanObject;
import cc.ivera.iam.file.application.model.PurgeCandidate;

import java.time.Instant;
import java.util.List;

/**
 * Persistence for the physical purge transaction (SPEC 35 §38/§72/§73).
 */
public interface FilePurgeRepository {

    /**
     * DELETED files with legal_hold = 0 whose retention is due: retention_until &lt;= now,
     * or when retention_until is NULL, created_at &lt;= {@code createdBeforeCutoff}
     * (configured default retention).
     */
    List<PurgeCandidate> findPurgeCandidates(Instant retentionDue, Instant createdBeforeCutoff, int limit);

    /** Recalculated count of ACTIVE references (status='ACTIVE' and active_slot=1). */
    int countActiveReferences(long tenantId, long fileId);

    /**
     * Counts other non-PURGED logical files across all tenants still pointing to the same
     * content-addressed physical object (DEF-110).
     */
    default int countOtherNonPurgedFilesForObject(long objectId, long excludingFileId) {
        return 0;
    }

    /** Counts every non-PURGED logical file (any tenant) still pointing at the object. */
    default int countNonPurgedFilesForObject(long objectId) {
        return 0;
    }

    /** Version-guarded iam_file DELETED -&gt; PURGING; returns 0 when the row moved concurrently. */
    int markFilePurging(long tenantId, long fileId, long expectedVersion);

    /**
     * iam_file_object ACTIVE/QUARANTINED -&gt; PURGING. Returns the number of rows claimed:
     * 0 means another reconciler already advances this object and the caller must skip it
     * (DEF-152).
     */
    default int markObjectPurging(long objectId) {
        return 1;
    }

    /** iam_file PURGING -&gt; PURGED and iam_file_object PURGING -&gt; PURGED. */
    void markPurged(long tenantId, long fileId, long objectId);

    /** Transitions only iam_file PURGING -&gt; PURGED when the physical object is still shared (DEF-110). */
    default void markFileOnlyPurged(long tenantId, long fileId) {
        markPurged(tenantId, fileId, 0L);
    }

    /**
     * Idempotent iam_file PURGING -&gt; PURGED used by stale-purge recovery, where a previous
     * attempt may already have applied the transition (DEF-154).
     */
    default void markFilePurgedOnly(long tenantId, long fileId) {
        markFileOnlyPurged(tenantId, fileId);
    }

    /** Rolls the file/object back from PURGING after a failed remote delete so it retries. */
    void revertPurging(long tenantId, long fileId, long objectId);

    /** Rolls only iam_file_object PURGING -&gt; ACTIVE back (orphan reclaim compensation). */
    default void revertObjectPurging(long objectId) {
    }

    /**
     * Global {@code iam_file_object} rows (ds0) with no non-PURGED {@code iam_file} reference
     * across any tenant shard. The join to the sharded {@code iam_file} carries no tenant
     * predicate and therefore broadcasts (§10.9.1), which is allowed on this background
     * reconcile path and is required to prove the object is unreferenced before its storage
     * bytes are deleted.
     *
     * @param createdBefore only objects created at or before this instant are eligible, so a
     *                      row still inside the ds0-committed / dsN-pending window is never
     *                      reclaimed (DEF-152)
     */
    default List<OrphanObject> findOrphanObjects(Instant createdBefore, int limit) {
        return List.of();
    }

    /** iam_file_object PURGING -&gt; PURGED; ds0-only, no tenant file row touched (orphan reclaim). */
    default void markObjectPurged(long objectId) {
    }

    /**
     * Files stranded in PURGING longer than the purge timeout, i.e. a Saga step failed or the
     * process crashed after the remote delete (DEF-154).
     */
    default List<PurgeCandidate> findStalePurgingFiles(Instant staleBefore, int limit) {
        return List.of();
    }
}
