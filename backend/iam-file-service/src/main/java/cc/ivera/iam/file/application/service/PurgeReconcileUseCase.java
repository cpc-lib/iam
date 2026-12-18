package cc.ivera.iam.file.application.service;

import cc.ivera.iam.file.application.model.OrphanObject;
import cc.ivera.iam.file.application.model.PurgeCandidate;
import cc.ivera.iam.file.application.port.out.FileObjectStoragePort;
import cc.ivera.iam.file.application.port.out.FilePurgeRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Physical purge worker (SPEC 35 §38/§72/§73/§74):
 *
 * <pre>
 * DELETED + retention due + legal hold absent
 *   -&gt; recalculate ACTIVE references; skip when &gt; 0 (never trust cached reference_count)
 *   -&gt; mark file/object PURGING (version guarded)
 *   -&gt; FileObjectStoragePort.delete(bucket, objectKey)
 *   -&gt; mark file/object PURGED
 * </pre>
 *
 * A failed remote delete rolls PURGING back so the candidate is retried on a later tick;
 * the logical file stays invisible throughout.
 */
public final class PurgeReconcileUseCase {

    private static final Logger log = LoggerFactory.getLogger(PurgeReconcileUseCase.class);

    private final FilePurgeRepository repository;
    private final FileObjectStoragePort storagePort;
    private final Clock clock;
    private final Duration defaultRetention;
    private final Duration purgingTimeout;
    private final Duration orphanGrace;

    public PurgeReconcileUseCase(
            FilePurgeRepository repository,
            FileObjectStoragePort storagePort,
            Clock clock,
            Duration defaultRetention) {
        this(repository, storagePort, clock, defaultRetention, Duration.ofMinutes(30), Duration.ofMinutes(15));
    }

    public PurgeReconcileUseCase(
            FilePurgeRepository repository,
            FileObjectStoragePort storagePort,
            Clock clock,
            Duration defaultRetention,
            Duration purgingTimeout,
            Duration orphanGrace) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.storagePort = Objects.requireNonNull(storagePort, "storagePort must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.defaultRetention = Objects.requireNonNull(defaultRetention, "defaultRetention must not be null");
        this.purgingTimeout = Objects.requireNonNull(purgingTimeout, "purgingTimeout must not be null");
        this.orphanGrace = Objects.requireNonNull(orphanGrace, "orphanGrace must not be null");
        if (defaultRetention.isNegative()) {
            throw new IllegalArgumentException("defaultRetention must not be negative");
        }
        if (purgingTimeout.isNegative() || purgingTimeout.isZero()) {
            throw new IllegalArgumentException("purgingTimeout must be positive");
        }
        if (orphanGrace.isNegative() || orphanGrace.isZero()) {
            throw new IllegalArgumentException("orphanGrace must be positive");
        }
    }

    public int purgeOnce(int limit) {
        Instant now = clock.instant();
        List<PurgeCandidate> candidates =
                repository.findPurgeCandidates(now, now.minus(defaultRetention), limit);
        int purged = 0;
        for (PurgeCandidate candidate : candidates) {
            try {
                if (repository.countActiveReferences(candidate.tenantId(), candidate.fileId()) > 0) {
                    continue;
                }
                if (repository.markFilePurging(
                        candidate.tenantId(), candidate.fileId(), candidate.version()) != 1) {
                    continue;
                }
                // DEF-110: Physical objects are content-addressed across tenants; only delete from S3/RustFS
                // when zero other non-PURGED logical files still reference this object_id.
                if (repository.countOtherNonPurgedFilesForObject(candidate.objectId(), candidate.fileId()) > 0) {
                    repository.markFileOnlyPurged(candidate.tenantId(), candidate.fileId());
                    purged++;
                    continue;
                }
                repository.markObjectPurging(candidate.objectId());
                try {
                    storagePort.delete(candidate.bucketName(), candidate.objectKey());
                } catch (RuntimeException ex) {
                    log.error("remote object delete failed for file {}; rolling back PURGING for retry",
                            candidate.fileId(), ex);
                    repository.revertPurging(
                            candidate.tenantId(), candidate.fileId(), candidate.objectId());
                    continue;
                }
                repository.markPurged(candidate.tenantId(), candidate.fileId(), candidate.objectId());
                purged++;
            } catch (RuntimeException ex) {
                log.error("purge processing failed for file {}", candidate.fileId(), ex);
            }
        }
        return purged;
    }

    /**
     * Reclaims global {@code iam_file_object} rows (ds0) that no longer have any non-PURGED
     * {@code iam_file} reference across any tenant shard. These orphans are produced when the
     * ds0 phase of a split write commits but the dsN phase fails (§10.9.8 red line 2).
     *
     * <p>DEF-152: a row is eligible only when it is older than {@code orphanGrace}, so an
     * upload that is merely between its ds0 commit and dsN commit is never mistaken for an
     * orphan. The reclaim also claims the object with a conditional ACTIVE -&gt; PURGING update
     * and re-counts references immediately before deleting storage bytes; a claim loss or a
     * newly appeared reference aborts the delete and compensates back to ACTIVE.</p>
     */
    public int reclaimOrphans(int limit) {
        if (limit <= 0) {
            return 0;
        }
        Instant createdBefore = clock.instant().minus(orphanGrace);
        List<OrphanObject> orphans = repository.findOrphanObjects(createdBefore, limit);
        int reclaimed = 0;
        for (OrphanObject orphan : orphans) {
            try {
                if (repository.markObjectPurging(orphan.id()) != 1) {
                    // Another reconciler already advanced this object.
                    continue;
                }
                if (repository.countNonPurgedFilesForObject(orphan.id()) > 0) {
                    // A file was linked inside the grace-window race; undo the claim.
                    repository.revertObjectPurging(orphan.id());
                    continue;
                }
                try {
                    storagePort.delete(orphan.bucketName(), orphan.objectKey());
                } catch (RuntimeException ex) {
                    log.error("orphan object storage delete failed for object {}; rolling back to ACTIVE for retry",
                            orphan.id(), ex);
                    repository.revertObjectPurging(orphan.id());
                    continue;
                }
                repository.markObjectPurged(orphan.id());
                reclaimed++;
            } catch (RuntimeException ex) {
                log.error("orphan reclaim failed for object {}", orphan.id(), ex);
            }
        }
        return reclaimed;
    }

    /**
     * Converges files stranded in PURGING by a failed Saga step or a crash after the remote
     * delete (DEF-154). Processing is idempotent: the remote delete is repeated (object storage
     * deletes are idempotent), the shared-object check is repeated, and the terminal writes are
     * applied with no-assert variants so an already-applied transition does not abort the pass.
     */
    public int resumeStalePurging(int limit) {
        if (limit <= 0) {
            return 0;
        }
        Instant staleBefore = clock.instant().minus(purgingTimeout);
        List<PurgeCandidate> candidates = repository.findStalePurgingFiles(staleBefore, limit);
        int resumed = 0;
        for (PurgeCandidate candidate : candidates) {
            try {
                if (repository.countOtherNonPurgedFilesForObject(
                        candidate.objectId(), candidate.fileId()) > 0) {
                    // The physical object is still shared: only close the logical file.
                    repository.markFilePurgedOnly(candidate.tenantId(), candidate.fileId());
                    resumed++;
                    continue;
                }
                storagePort.delete(candidate.bucketName(), candidate.objectKey());
                repository.markFilePurgedOnly(candidate.tenantId(), candidate.fileId());
                repository.markObjectPurged(candidate.objectId());
                resumed++;
            } catch (RuntimeException ex) {
                log.error("stale PURGING resume failed for file {}; will retry on a later tick",
                        candidate.fileId(), ex);
            }
        }
        return resumed;
    }
}
