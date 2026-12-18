package cc.ivera.iam.file.infrastructure.worker;

import cc.ivera.iam.file.application.service.PurgeReconcileUseCase;
import cc.ivera.iam.lock.DistributedLockPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Duration;
import java.util.Objects;

/**
 * Physical purge poller (SPEC 35 §38/§72/§73), guarded by {@link DistributedLockPort} in multi-replica prod (DEF-110).
 */
public final class ScheduledPurgeReconciler {

    private static final Logger log = LoggerFactory.getLogger(ScheduledPurgeReconciler.class);
    private static final String LOCK_KEY = "iam:lock:file:purge-reconcile";
    private static final Duration LOCK_LEASE = Duration.ofMinutes(5);

    private final PurgeReconcileUseCase useCase;
    private final int batchSize;
    private final DistributedLockPort distributedLock;

    public ScheduledPurgeReconciler(PurgeReconcileUseCase useCase, int batchSize) {
        this(useCase, batchSize, null);
    }

    public ScheduledPurgeReconciler(
            PurgeReconcileUseCase useCase, int batchSize, DistributedLockPort distributedLock) {
        this.useCase = Objects.requireNonNull(useCase, "useCase must not be null");
        this.batchSize = batchSize;
        this.distributedLock = distributedLock;
    }

    @Scheduled(
            fixedDelayString = "${iam.file.purge.poll-interval:10m}",
            initialDelayString = "${iam.file.purge.poll-interval:10m}")
    public void poll() {
        if (distributedLock != null) {
            distributedLock.runWithLock(LOCK_KEY, LOCK_LEASE, this::runOnce);
            return;
        }
        runOnce();
    }

    private void runOnce() {
        try {
            int purged = useCase.purgeOnce(batchSize);
            log.debug("purge reconcile tick purged {} files", purged);
        } catch (RuntimeException ex) {
            log.error("scheduled purge reconcile tick failed", ex);
        }
        try {
            // Sweep orphan global object rows produced by split-write ds0/dsN phase gaps
            // (§10.9.8 red line 2) so ds0 metadata and object-storage bytes do not leak.
            int reclaimed = useCase.reclaimOrphans(batchSize);
            if (reclaimed > 0) {
                log.info("orphan object reclaim tick reclaimed {} object(s)", reclaimed);
            }
        } catch (RuntimeException ex) {
            log.error("scheduled orphan object reclaim tick failed", ex);
        }
        try {
            // DEF-154: converge files stranded in PURGING by a failed Saga step or a crash.
            int resumed = useCase.resumeStalePurging(batchSize);
            if (resumed > 0) {
                log.info("stale purge tick converged {} file(s)", resumed);
            }
        } catch (RuntimeException ex) {
            log.error("scheduled stale purge resume tick failed", ex);
        }
    }
}
