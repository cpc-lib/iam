package cc.ivera.iam.workflow.infrastructure.persistence;

import cc.ivera.iam.lock.DistributedLockPort;
import cc.ivera.iam.workflow.infrastructure.persistence.mapper.WorkflowPersistenceMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Scheduled bounded retention cleanup task for {@code iam_wf_callback_outbox} SENT rows (DEF-105).
 */
public class ScheduledWorkflowOutboxCleanupTask {

    private static final Logger log = LoggerFactory.getLogger(ScheduledWorkflowOutboxCleanupTask.class);
    private static final String LOCK_KEY = "iam:lock:workflow:outbox-cleanup";
    private static final Duration LOCK_LEASE = Duration.ofMinutes(5);

    private final WorkflowPersistenceMapper mapper;
    private final DistributedLockPort distributedLockPort;
    private final Clock clock;
    private final Duration retention;
    private final int batchSize;
    private final int maxBatchesPerRun;

    public ScheduledWorkflowOutboxCleanupTask(
            WorkflowPersistenceMapper mapper,
            DistributedLockPort distributedLockPort,
            Clock clock,
            Duration retention,
            int batchSize,
            int maxBatchesPerRun) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
        this.distributedLockPort = distributedLockPort;
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.retention = (retention == null || retention.isNegative()) ? Duration.ofDays(7) : retention;
        this.batchSize = Math.max(1, Math.min(batchSize, 5_000));
        this.maxBatchesPerRun = Math.max(1, Math.min(maxBatchesPerRun, 100));
    }

    @Scheduled(fixedDelayString = "${iam.workflow.outbox-cleanup-interval-ms:3600000}")
    public int purgeSentCallbacks() {
        if (distributedLockPort != null) {
            Optional<DistributedLockPort.LockHandle> lock = distributedLockPort.tryLock(LOCK_KEY, LOCK_LEASE);
            if (lock.isEmpty()) {
                return 0;
            }
            try (DistributedLockPort.LockHandle ignored = lock.get()) {
                return runBoundedPurge();
            }
        }
        return runBoundedPurge();
    }

    private int runBoundedPurge() {
        Instant cutoff = clock.instant().minus(retention);
        int totalDeleted = 0;
        for (int i = 0; i < maxBatchesPerRun; i++) {
            int deleted = mapper.deleteSentOutboxBefore(cutoff, batchSize);
            totalDeleted += deleted;
            if (deleted < batchSize) {
                break;
            }
        }
        if (totalDeleted > 0) {
            log.info("Purged {} SENT iam_wf_callback_outbox rows older than {}", totalDeleted, cutoff);
        }
        return totalDeleted;
    }
}
