package cc.ivera.iam.outbox;

import cc.ivera.iam.lock.DistributedLockPort;
import cc.ivera.iam.outbox.mapper.OutboxPersistenceMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Scheduled bounded retention cleanup task for {@code sys_outbox_event} PUBLISHED rows (DEF-100).
 * Uses bounded batch deletes ({@code LIMIT}) and optional {@link DistributedLockPort} mutex.
 */
public class ScheduledOutboxCleanupTask {

    private static final Logger log = LoggerFactory.getLogger(ScheduledOutboxCleanupTask.class);
    private static final String LOCK_KEY_PREFIX = "iam:lock:outbox:cleanup:";
    private static final Duration LOCK_LEASE = Duration.ofMinutes(5);

    private final OutboxPersistenceMapper mapper;
    private final DistributedLockPort distributedLockPort;
    private final Clock clock;
    private final Duration retention;
    private final int batchSize;
    private final int maxBatchesPerRun;
    private final String lockKey;

    public ScheduledOutboxCleanupTask(
            OutboxPersistenceMapper mapper,
            DistributedLockPort distributedLockPort,
            Clock clock,
            Duration retention,
            int batchSize,
            int maxBatchesPerRun) {
        this(mapper, distributedLockPort, clock, retention, batchSize, maxBatchesPerRun, "default");
    }

    public ScheduledOutboxCleanupTask(
            OutboxPersistenceMapper mapper,
            DistributedLockPort distributedLockPort,
            Clock clock,
            Duration retention,
            int batchSize,
            int maxBatchesPerRun,
            String serviceName) {
        this.mapper = Objects.requireNonNull(mapper, "mapper must not be null");
        this.distributedLockPort = distributedLockPort;
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
        this.retention = (retention == null || retention.isNegative()) ? Duration.ofDays(7) : retention;
        this.batchSize = Math.max(1, Math.min(batchSize, 5_000));
        this.maxBatchesPerRun = Math.max(1, Math.min(maxBatchesPerRun, 100));
        String normalizedService = (serviceName == null || serviceName.isBlank()) ? "default" : serviceName.trim();
        this.lockKey = LOCK_KEY_PREFIX + normalizedService;
    }

    @Scheduled(fixedDelayString = "${iam.outbox.relay.cleanup-fixed-delay-ms:3600000}")
    public int purgePublishedEvents() {
        if (distributedLockPort != null) {
            Optional<DistributedLockPort.LockHandle> lock = distributedLockPort.tryLock(lockKey, LOCK_LEASE);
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
            int deleted = mapper.deletePublishedBefore(cutoff, batchSize);
            totalDeleted += deleted;
            if (deleted < batchSize) {
                break;
            }
        }
        if (totalDeleted > 0) {
            log.info("Purged {} PUBLISHED sys_outbox_event rows older than {}", totalDeleted, cutoff);
        }
        return totalDeleted;
    }
}
