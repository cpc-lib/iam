package cc.ivera.iam.job.infrastructure.persistence;

import cc.ivera.iam.job.infrastructure.persistence.mapper.JobPersistenceMapper;
import cc.ivera.iam.lock.DistributedLockPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Scheduled bounded retention cleanup task for {@code iam_job_execution_log} (DEF-100).
 * Prevents unbounded growth of execution history rows using indexed {@code created_at} batch deletes.
 */
public class ScheduledJobExecutionCleanupTask {

    private static final Logger log = LoggerFactory.getLogger(ScheduledJobExecutionCleanupTask.class);
    private static final String LOCK_KEY = "iam:job:execution-log:cleanup";
    private static final Duration LOCK_LEASE = Duration.ofMinutes(5);

    private final JobPersistenceMapper mapper;
    private final DistributedLockPort distributedLockPort;
    private final Clock clock;
    private final Duration retention;
    private final int batchSize;
    private final int maxBatchesPerRun;

    public ScheduledJobExecutionCleanupTask(
            JobPersistenceMapper mapper,
            DistributedLockPort distributedLockPort,
            Clock clock,
            Duration retention,
            int batchSize,
            int maxBatchesPerRun) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
        this.distributedLockPort = distributedLockPort;
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.retention = (retention == null || retention.isNegative()) ? Duration.ofDays(30) : retention;
        this.batchSize = Math.max(1, Math.min(batchSize, 5_000));
        this.maxBatchesPerRun = Math.max(1, Math.min(maxBatchesPerRun, 100));
    }

    @Scheduled(fixedDelayString = "${iam.job.execution-log.cleanup-fixed-delay-ms:21600000}")
    public int purgeExpiredExecutionLogs() {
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
            int deleted = mapper.deleteExecutionLogsBefore(cutoff, batchSize);
            totalDeleted += deleted;
            if (deleted < batchSize) {
                break;
            }
        }
        if (totalDeleted > 0) {
            log.info("Purged {} iam_job_execution_log rows older than {}", totalDeleted, cutoff);
        }
        return totalDeleted;
    }
}
