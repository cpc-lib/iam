package cc.ivera.iam.file.application.service;

import cc.ivera.iam.file.application.model.OrphanObject;
import cc.ivera.iam.file.application.model.PurgeCandidate;
import cc.ivera.iam.file.application.port.out.FileObjectStoragePort;
import cc.ivera.iam.file.application.port.out.FilePurgeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PurgeReconcileUseCaseTest {

    private static final Instant NOW = Instant.parse("2026-09-24T10:00:00Z");

    private StubPurgeRepository repository;
    private StubStorage storage;
    private PurgeReconcileUseCase useCase;

    @BeforeEach
    void setUp() {
        repository = new StubPurgeRepository();
        storage = new StubStorage();
        useCase = new PurgeReconcileUseCase(
                repository, storage, Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofDays(30));
    }

    @Test
    void purgingCallsStorageThenMarksPurged() {
        repository.candidates.add(candidate());

        int purged = useCase.purgeOnce(50);

        assertThat(purged).isOne();
        assertThat(repository.events).containsExactly(
                "filePurging:101@0", "objectPurging:201", "purged:101/201");
        assertThat(storage.deletedKeys).containsExactly("k/iam-file-local");
        assertThat(repository.reverted).isEmpty();
    }

    @Test
    void fileWithRecalculatedActiveReferenceIsSkipped() {
        repository.candidates.add(candidate());
        repository.activeReferences = 1;

        int purged = useCase.purgeOnce(50);

        assertThat(purged).isZero();
        assertThat(repository.events).isEmpty();
        assertThat(storage.deletedKeys).isEmpty();
    }

    @Test
    void legalHoldAndRetentionFilterAtRepositoryYieldsNoPurge() {
        // No candidates returned: the repository SQL already excludes legal_hold = 1 and
        // files whose retention_until / default retention has not been reached.
        int purged = useCase.purgeOnce(50);

        assertThat(purged).isZero();
        assertThat(repository.events).isEmpty();
        assertThat(storage.deletedKeys).isEmpty();
    }

    @Test
    void remoteDeleteFailureRollsBackForRetry() {
        repository.candidates.add(candidate());
        storage.fail = true;

        int purged = useCase.purgeOnce(50);

        assertThat(purged).isZero();
        assertThat(repository.events).containsExactly(
                "filePurging:101@0", "objectPurging:201", "revert:101/201");
    }

    @Test
    void reclaimOrphansDeletesStorageAndMarksObjectPurged() {
        repository.orphans.add(new OrphanObject(201L, "iam-file-local", "orphan-key", "ACTIVE"));

        int reclaimed = useCase.reclaimOrphans(50);

        assertThat(reclaimed).isOne();
        assertThat(repository.events).containsExactly("objectPurging:201", "objectPurged:201");
        assertThat(storage.deletedKeys).containsExactly("orphan-key/iam-file-local");
    }

    @Test
    void reclaimOrphansCompensatesBackToActiveWhenStorageFails() {
        repository.orphans.add(new OrphanObject(201L, "iam-file-local", "orphan-key", "ACTIVE"));
        storage.fail = true;

        int reclaimed = useCase.reclaimOrphans(50);

        assertThat(reclaimed).isZero();
        assertThat(repository.events).containsExactly("objectPurging:201", "revertObject:201");
        assertThat(storage.deletedKeys).isEmpty();
    }

    @Test
    void reclaimOrphansUsesGraceCutoffSoInFlightUploadsAreNotReclaimed() {
        repository.orphans.add(new OrphanObject(201L, "iam-file-local", "orphan-key", "ACTIVE"));

        useCase.reclaimOrphans(50);

        // Cutoff must lag "now" by the orphan grace window, never equal to it.
        assertThat(repository.lastOrphanCutoff).isEqualTo(NOW.minusSeconds(900));
    }

    @Test
    void reclaimOrphansSkipsObjectAlreadyClaimedByAnotherReconciler() {
        repository.orphans.add(new OrphanObject(201L, "iam-file-local", "orphan-key", "ACTIVE"));
        repository.orphanClaimRows = 0;

        int reclaimed = useCase.reclaimOrphans(50);

        assertThat(reclaimed).isZero();
        assertThat(repository.events).containsExactly("objectPurging:201");
        assertThat(storage.deletedKeys).isEmpty();
    }

    @Test
    void reclaimOrphansAbortsAndCompensatesWhenReferenceReappears() {
        repository.orphans.add(new OrphanObject(201L, "iam-file-local", "orphan-key", "ACTIVE"));
        repository.nonPurgedFilesForObject = 1L;

        int reclaimed = useCase.reclaimOrphans(50);

        assertThat(reclaimed).isZero();
        assertThat(repository.events).containsExactly("objectPurging:201", "revertObject:201");
        assertThat(storage.deletedKeys).isEmpty();
    }

    @Test
    void resumeStalePurgingConvergesExclusiveObject() {
        repository.stalePurging.add(candidate());

        int resumed = useCase.resumeStalePurging(50);

        assertThat(resumed).isOne();
        assertThat(storage.deletedKeys).containsExactly("k/iam-file-local");
        assertThat(repository.events).containsExactly("filePurgedOnly:101", "objectPurged:201");
        assertThat(repository.lastStaleBefore).isEqualTo(NOW.minusSeconds(1800));
    }

    @Test
    void resumeStalePurgingOnlyClosesFileWhenObjectIsStillShared() {
        repository.stalePurging.add(candidate());
        repository.nonPurgedFilesForObject = 2L;

        int resumed = useCase.resumeStalePurging(50);

        assertThat(resumed).isOne();
        assertThat(storage.deletedKeys).isEmpty();
        assertThat(repository.events).containsExactly("filePurgedOnly:101");
    }

    @Test
    void resumeStalePurgingKeepsCandidateWhenStorageStillFails() {
        repository.stalePurging.add(candidate());
        storage.fail = true;

        int resumed = useCase.resumeStalePurging(50);

        assertThat(resumed).isZero();
        assertThat(repository.events).isEmpty();
    }

    @Test
    void reclaimOrphansZeroLimitIsNoOp() {
        int reclaimed = useCase.reclaimOrphans(0);

        assertThat(reclaimed).isZero();
        assertThat(repository.events).isEmpty();
    }

    private static PurgeCandidate candidate() {
        return new PurgeCandidate(7L, 101L, 201L, "iam-file-local", "k", 0L);
    }

    private static final class StubStorage implements FileObjectStoragePort {

        private final List<String> deletedKeys = new ArrayList<>();
        private boolean fail;

        @Override
        public void delete(String bucketName, String objectKey) {
            if (fail) {
                throw new IllegalStateException("object store unavailable");
            }
            deletedKeys.add(objectKey + "/" + bucketName);
        }
    }

    private static final class StubPurgeRepository implements FilePurgeRepository {

        private final List<PurgeCandidate> candidates = new ArrayList<>();
        private final List<PurgeCandidate> stalePurging = new ArrayList<>();
        private final List<OrphanObject> orphans = new ArrayList<>();
        private final List<String> events = new ArrayList<>();
        private final List<String> reverted = new ArrayList<>();
        private int activeReferences;
        private long nonPurgedFilesForObject;
        private int orphanClaimRows = 1;
        private Instant lastOrphanCutoff;
        private Instant lastStaleBefore;

        @Override
        public List<OrphanObject> findOrphanObjects(Instant createdBefore, int limit) {
            lastOrphanCutoff = createdBefore;
            return List.copyOf(orphans);
        }

        @Override
        public List<PurgeCandidate> findStalePurgingFiles(Instant staleBefore, int limit) {
            lastStaleBefore = staleBefore;
            return List.copyOf(stalePurging);
        }

        @Override
        public int countNonPurgedFilesForObject(long objectId) {
            return (int) nonPurgedFilesForObject;
        }

        @Override
        public int countOtherNonPurgedFilesForObject(long objectId, long excludingFileId) {
            return (int) nonPurgedFilesForObject;
        }

        @Override
        public void markFilePurgedOnly(long tenantId, long fileId) {
            events.add("filePurgedOnly:" + fileId);
        }

        @Override
        public void revertObjectPurging(long objectId) {
            events.add("revertObject:" + objectId);
            reverted.add("revertObject:" + objectId);
        }

        @Override
        public List<PurgeCandidate> findPurgeCandidates(Instant retentionDue, Instant createdBeforeCutoff,
                                                        int limit) {
            return List.copyOf(candidates);
        }

        @Override
        public int countActiveReferences(long tenantId, long fileId) {
            return activeReferences;
        }

        @Override
        public int markFilePurging(long tenantId, long fileId, long expectedVersion) {
            events.add("filePurging:" + fileId + "@" + expectedVersion);
            return 1;
        }

        @Override
        public int markObjectPurging(long objectId) {
            events.add("objectPurging:" + objectId);
            return orphanClaimRows;
        }

        @Override
        public void markObjectPurged(long objectId) {
            events.add("objectPurged:" + objectId);
        }

        @Override
        public void markPurged(long tenantId, long fileId, long objectId) {
            events.add("purged:" + fileId + "/" + objectId);
        }

        @Override
        public void revertPurging(long tenantId, long fileId, long objectId) {
            String event = "revert:" + fileId + "/" + objectId;
            events.add(event);
            reverted.add(event);
        }
    }
}
